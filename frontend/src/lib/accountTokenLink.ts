import { useEffect, useState } from "react";

export const EMAIL_VERIFIED_SIGNAL = "ecotrace-email-verified";

export function readAccountToken(): string | null {
  return new URLSearchParams(window.location.hash.slice(1)).get("token");
}
export function useAccountToken(): string | null {
  // Pure initializer is safe when StrictMode invokes it twice before the effect.
  const [token] = useState(readAccountToken);
  useEffect(() => {
    window.history.replaceState(window.history.state, "", window.location.pathname + window.location.search);
  }, []);
  return token;
}
