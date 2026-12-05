import { useState } from "react";
import { GoogleLogin } from "@react-oauth/google";
import type { CredentialResponse } from "@react-oauth/google";
import { useNavigate } from "react-router-dom";
import { useSession } from "../auth/SessionContext";

export function LoginPage() {
  const { signIn } = useSession();
  const navigate = useNavigate();
  const [error, setError] = useState<string | null>(null);

  function handleGoogleSuccess(response: CredentialResponse) {
    if (!response.credential) {
      setError("O Google não retornou uma credencial válida. Tente novamente.");
      return;
    }

    signIn(response.credential);
    navigate("/dashboard", { replace: true });
  }

  return (
    <div className="login-screen">
      <header className="login-nav">
        <a className="login-brand" href="/login" aria-label="Criticando">
          <img src="/mascot-d20.png" alt="" />
          <span>Criticando</span>
        </a>
        <span className="login-tagline">PARA MESAS QUE RENDEM HISTÓRIAS</span>
      </header>

      <main className="login-main">
        <section className="login-card" aria-labelledby="login-title">
          <img className="login-mascot" src="/mascot-d20.png" alt="Mímico D20" />
          <h1 id="login-title" className="login-title">
            CRITICANDO
          </h1>
          <p className="login-headline">
            A aventura rende histórias.
            <br />
            A gente guarda os feitos.
          </p>
          <p className="login-description">
            Premie sua mesa com conquistas, figurinhas no WhatsApp e um mural para lembrar de cada
            cena.
          </p>

          <div className="login-google">
            <GoogleLogin
              onSuccess={handleGoogleSuccess}
              onError={() => setError("Não foi possível entrar com o Google. Tente novamente.")}
              text="signin_with"
              theme="outline"
              shape="rectangular"
              size="large"
              width="400"
              locale="pt-BR"
            />
          </div>

          {error && (
            <p role="alert" className="login-error">
              {error}
            </p>
          )}

          <p className="login-note">
            Só o narrador precisa entrar.
            <br />
            Jogadores veem o mural sem login.
          </p>
        </section>
      </main>

      <footer className="login-footer">
        <p>Feito para boas mesas — e péssimas rolagens.</p>
        <p>Privacidade&nbsp; · &nbsp;Termos de uso</p>
      </footer>
    </div>
  );
}
