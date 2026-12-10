import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import path from 'node:path';
import { DefaultAzureCredential } from '@azure/identity';
import { BlobServiceClient } from '@azure/storage-blob';

function sha256(buffer) {
  return crypto.createHash('sha256').update(buffer).digest('hex');
}

function toPosixRelativePath(baseDir, filePath) {
  return path.relative(baseDir, filePath).split(path.sep).join('/');
}

function resolveSafeLocalPath(baseDir, blobName) {
  const normalized = path.posix.normalize(blobName).replace(/^\/+/, '');
  if (!normalized || normalized === '.' || normalized.startsWith('..') || normalized.includes('/../')) {
    return null;
  }
  const target = path.resolve(baseDir, ...normalized.split('/'));
  const resolvedBase = path.resolve(baseDir);
  if (!target.startsWith(`${resolvedBase}${path.sep}`)) {
    return null;
  }
  return target;
}

async function listLocalFiles(dirPath, rootDir = dirPath) {
  let entries;
  try {
    entries = await fs.readdir(dirPath, { withFileTypes: true });
  } catch (err) {
    if (err?.code === 'ENOENT') {
      return [];
    }
    throw err;
  }

  const files = [];
  for (const entry of entries) {
    const fullPath = path.join(dirPath, entry.name);
    if (entry.isDirectory()) {
      files.push(...(await listLocalFiles(fullPath, rootDir)));
    } else if (entry.isFile()) {
      files.push({
        fullPath,
        relativePath: toPosixRelativePath(rootDir, fullPath)
      });
    }
  }
  return files;
}

async function clearLocalDirectoryContents(dirPath) {
  await fs.mkdir(dirPath, { recursive: true });
  const entries = await fs.readdir(dirPath, { withFileTypes: true });
  await Promise.all(
    entries.map((entry) =>
      fs.rm(path.join(dirPath, entry.name), { recursive: true, force: true })
    )
  );
}

async function streamToBuffer(readableStream) {
  if (!readableStream) {
    return Buffer.alloc(0);
  }
  const chunks = [];
  for await (const chunk of readableStream) {
    chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
  }
  return Buffer.concat(chunks);
}

function buildContainerClient(config, logger) {
  const containerName = config.sessionBlobContainerName || 'whatsapp-session';

  if (config.storageConnectionString) {
    const serviceClient = BlobServiceClient.fromConnectionString(config.storageConnectionString);
    logger?.info?.(
      { containerName },
      'Persistência de sessão WhatsApp configurada via Azure Blob Storage (Connection String).'
    );
    return serviceClient.getContainerClient(containerName);
  }

  if (config.storageBlobEndpoint) {
    const credentialOptions = config.azureClientId
      ? { managedIdentityClientId: config.azureClientId }
      : undefined;
    const credential = new DefaultAzureCredential(credentialOptions);
    const serviceClient = new BlobServiceClient(config.storageBlobEndpoint, credential);
    logger?.info?.(
      {
        containerName,
        blobEndpoint: config.storageBlobEndpoint,
        hasManagedIdentityClientId: Boolean(config.azureClientId)
      },
      'Persistência de sessão WhatsApp configurada via Azure Blob Storage (Managed Identity).'
    );
    return serviceClient.getContainerClient(containerName);
  }

  logger?.info?.(
    { sessionDir: config.sessionDir },
    'STORAGE_BLOB_ENDPOINT ausente; sessão do WhatsApp será mantida apenas no filesystem local.'
  );
  return null;
}

export function createBlobSessionStore({ config, logger, containerClient } = {}) {
  const resolvedContainerClient =
    containerClient !== undefined ? containerClient : buildContainerClient(config || {}, logger);
  const debounceMs = config?.sessionSyncDebounceMs ?? 1000;

  if (!resolvedContainerClient) {
    return {
      enabled: false,
      async restoreToDir(sessionDir) {
        await fs.mkdir(sessionDir, { recursive: true });
        return 0;
      },
      async syncFromDir() {
        return { uploaded: 0, deleted: 0 };
      },
      scheduleSync() {},
      async flushSync() {
        return { uploaded: 0, deleted: 0 };
      },
      async clearSession(sessionDir) {
        await clearLocalDirectoryContents(sessionDir);
      }
    };
  }

  const lastSyncedHashes = new Map();
  let debounceTimer = null;
  let syncChain = Promise.resolve({ uploaded: 0, deleted: 0 });
  let dirtyDuringSync = false;

  async function restoreToDir(sessionDir) {
    await fs.mkdir(sessionDir, { recursive: true });
    let restoredCount = 0;

    for await (const blob of resolvedContainerClient.listBlobsFlat()) {
      const localPath = resolveSafeLocalPath(sessionDir, blob.name);
      if (!localPath) {
        logger?.warn?.({ blobName: blob.name }, 'Ignorando blob com caminho inválido na restauração.');
        continue;
      }

      const blobClient = resolvedContainerClient.getBlockBlobClient(blob.name);
      const downloadResponse = await blobClient.download(0);
      const content = await streamToBuffer(downloadResponse.readableStreamBody);

      await fs.mkdir(path.dirname(localPath), { recursive: true });
      await fs.writeFile(localPath, content);

      lastSyncedHashes.set(blob.name, sha256(content));
      restoredCount += 1;
    }

    logger?.info?.(
      { restoredCount, sessionDir, containerName: config?.sessionBlobContainerName || 'whatsapp-session' },
      restoredCount > 0
        ? 'Sessão do WhatsApp restaurada do Azure Blob Storage.'
        : 'Nenhuma sessão prévia encontrada no Azure Blob Storage; aguardando pareamento via QR Code.'
    );
    return restoredCount;
  }

  async function performSync(sessionDir) {
    const localFiles = await listLocalFiles(sessionDir);
    const presentNames = new Set();
    let uploaded = 0;
    let deleted = 0;

    for (const file of localFiles) {
      presentNames.add(file.relativePath);
      let buffer;
      try {
        buffer = await fs.readFile(file.fullPath);
      } catch (err) {
        if (err?.code === 'ENOENT') {
          presentNames.delete(file.relativePath);
          continue;
        }
        throw err;
      }

      const digest = sha256(buffer);
      if (lastSyncedHashes.get(file.relativePath) === digest) {
        continue;
      }

      const blobClient = resolvedContainerClient.getBlockBlobClient(file.relativePath);
      await blobClient.uploadData(buffer, {
        blobHTTPHeaders: { blobContentType: 'application/octet-stream' }
      });
      lastSyncedHashes.set(file.relativePath, digest);
      uploaded += 1;
    }

    for (const trackedName of Array.from(lastSyncedHashes.keys())) {
      if (!presentNames.has(trackedName)) {
        try {
          await resolvedContainerClient.deleteBlob(trackedName);
          deleted += 1;
        } catch (err) {
          if (err?.statusCode !== 404) {
            throw err;
          }
        }
        lastSyncedHashes.delete(trackedName);
      }
    }

    if (uploaded > 0 || deleted > 0) {
      logger?.debug?.(
        { uploaded, deleted },
        'Arquivos de sessão WhatsApp sincronizados com o Azure Blob Storage.'
      );
    }

    return { uploaded, deleted };
  }

  function enqueueSync(sessionDir) {
    dirtyDuringSync = true;
    syncChain = syncChain
      .catch(() => ({ uploaded: 0, deleted: 0 }))
      .then(async () => {
        let totalUploaded = 0;
        let totalDeleted = 0;
        while (dirtyDuringSync) {
          dirtyDuringSync = false;
          const result = await performSync(sessionDir);
          totalUploaded += result.uploaded;
          totalDeleted += result.deleted;
        }
        return { uploaded: totalUploaded, deleted: totalDeleted };
      });
    return syncChain;
  }

  function scheduleSync(sessionDir) {
    if (debounceTimer) {
      clearTimeout(debounceTimer);
    }
    debounceTimer = setTimeout(() => {
      debounceTimer = null;
      enqueueSync(sessionDir).catch((err) => {
        logger?.error?.({ err }, 'Falha ao sincronizar sessão WhatsApp com o Azure Blob Storage.');
      });
    }, debounceMs);
    if (typeof debounceTimer.unref === 'function') {
      debounceTimer.unref();
    }
  }

  async function flushSync(sessionDir) {
    if (debounceTimer) {
      clearTimeout(debounceTimer);
      debounceTimer = null;
    }
    return enqueueSync(sessionDir);
  }

  async function clearSession(sessionDir) {
    if (debounceTimer) {
      clearTimeout(debounceTimer);
      debounceTimer = null;
    }
    dirtyDuringSync = false;
    await syncChain.catch(() => {});

    await clearLocalDirectoryContents(sessionDir);

    let deletedBlobs = 0;
    for await (const blob of resolvedContainerClient.listBlobsFlat()) {
      try {
        await resolvedContainerClient.deleteBlob(blob.name);
        deletedBlobs += 1;
      } catch (err) {
        if (err?.statusCode !== 404) {
          throw err;
        }
      }
    }
    lastSyncedHashes.clear();

    logger?.warn?.(
      { deletedBlobs, sessionDir },
      'Sessão do WhatsApp limpa localmente e no Azure Blob Storage.'
    );
  }

  return {
    enabled: true,
    restoreToDir,
    syncFromDir: enqueueSync,
    scheduleSync,
    flushSync,
    clearSession
  };
}
