import pino from 'pino';
import { loadConfig } from './config.js';
import { createBaileysGateway } from './baileysClient.js';
import { createGatewayApp } from './app.js';

async function bootstrap() {
  const config = loadConfig(process.env);
  const logger = pino({ level: config.logLevel });

  const gateway = await createBaileysGateway({ config, logger });
  const app = createGatewayApp({
    gateway,
    whatsappApiKey: config.whatsappApiKey,
    gatewayToken: config.gatewayToken,
    logger
  });

  const server = app.listen(config.port, '0.0.0.0', () => {
    logger.info(
      { host: '0.0.0.0', port: config.port, sessionDir: config.sessionDir },
      'Criticando WhatsApp Gateway iniciado com sucesso.'
    );
  });

  const shutdown = async (signal) => {
    logger.info({ signal }, 'Encerrando Criticando WhatsApp Gateway...');
    await gateway.close();
    server.close(() => process.exit(0));
  };

  process.on('SIGTERM', () => shutdown('SIGTERM'));
  process.on('SIGINT', () => shutdown('SIGINT'));
}

bootstrap().catch((err) => {
  console.error('Falha fatal ao iniciar WhatsApp Gateway:', err);
  process.exit(1);
});
