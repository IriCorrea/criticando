import { useParams } from "react-router-dom";

export function MuralPage() {
  const { publicSlug } = useParams();

  return (
    <main className="min-h-screen bg-canvas px-5 py-10 text-ink">
      <section className="mx-auto max-w-3xl rounded-3xl border border-line bg-surface p-8 shadow-card">
        <p className="text-sm font-medium text-muted">Mural público</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Troféus da campanha</h1>
        <p className="mt-3 text-muted">Esta página pública será implementada na próxima etapa.</p>
        <p className="mt-6 text-xs text-muted">Campanha: {publicSlug}</p>
      </section>
    </main>
  );
}
