// Browser-only staging entry point. Never take the destination from URL parameters.
export function stagingOrigin(origin: string): string {
  const url = new URL(origin);
  if (url.origin === origin && (
    (url.protocol === 'https:' && !url.port && /^\d+\.\d+\.\d+\.\d+$/.test(url.hostname)) ||
    origin === 'http://127.0.0.1:18443'
  )) return origin;
  throw new Error('Staging requires HTTPS on the staging IP or the local tunnel');
}
