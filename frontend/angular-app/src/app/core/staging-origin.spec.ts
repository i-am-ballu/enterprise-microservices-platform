import { stagingOrigin } from './staging-origin';

describe('staging API origin', () => {
  it('keeps the HTTPS IPv4 origin and the exact local tunnel', () => {
    for (const origin of ['https://192.0.2.1', 'http://127.0.0.1:18443']) {
      expect(stagingOrigin(origin)).toBe(origin);
    }
  });
  it('rejects public HTTP, other ports, credentials, paths and non-IP destinations', () => {
    for (const origin of ['http://192.0.2.1', 'http://127.0.0.1:8080', 'https://192.0.2.1:8443',
      'https://user@192.0.2.1', 'https://192.0.2.1/api', 'https://example.org', 'null']) {
      expect(() => stagingOrigin(origin)).toThrow();
    }
  });
});
