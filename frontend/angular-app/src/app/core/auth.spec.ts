import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { PLATFORM_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { API_ORIGIN, User } from './api';
import { AuthService } from './auth.service';
import { authInterceptor } from './auth.interceptor';

const origin = 'https://api.example.test';
const login = origin + '/api/auth/login';
const me = origin + '/api/auth/me';
const user: User = {
  userId: 23,
  username: 'tester',
  displayName: 'Test user',
  active: true,
  roles: ['WAREHOUSE_MANAGER'],
};

function setup(platform = 'browser') {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_ORIGIN, useValue: origin },
      { provide: PLATFORM_ID, useValue: platform },
    ],
  });
  const auth = TestBed.inject(AuthService);
  const http = TestBed.inject(HttpTestingController);
  const client = TestBed.inject(HttpClient);
  const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  function start() {
    const token = crypto.randomUUID();
    const next = vi.fn();
    const error = vi.fn();
    auth
      .login({ username: user.username, password: crypto.randomUUID() })
      .subscribe({ next, error });
    const post = http.expectOne(login);
    expect(post.request.method).toBe('POST');
    expect(post.request.headers.has('Authorization')).toBe(false);
    expect(post.request.transferCache).toBe(false);
    post.flush({ user, tokenType: 'Bearer', expiresIn: 1800, accessToken: token });
    expect(auth.user()).toBeNull();
    expect(auth.accessToken()).toBeNull();
    const profile = http.expectOne(me);
    expect(profile.request.headers.get('Authorization')).toBe('Bearer ' + token);
    expect(profile.request.redirect).toBe('error');
    return { token, profile, next, error };
  }
  return { auth, http, client, navigate, start };
}

describe('in-memory authentication', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    vi.useRealTimers();
  });

  it('commits only the verified profile and refreshes current roles', () => {
    const { auth, http, start } = setup();
    const { profile, next } = start();
    const verified = { ...user, roles: ['AUTHORIZED_FINANCE_USER'] };
    profile.flush(verified);
    expect(next).toHaveBeenCalledWith(verified);
    expect(auth.user()).toEqual(verified);
    auth.currentUser().subscribe();
    http.expectOne(me).flush(user);
    expect(auth.user()).toEqual(user);
  });

  it.each([
    { ...user, userId: 24 },
    { ...user, username: 'other' },
    { ...user, active: false },
    { ...user, roles: ['UNKNOWN'] },
  ])('refuses inconsistent or invalid current identity %#', (invalid) => {
    const { auth, start } = setup();
    const { profile, error } = start();
    profile.flush(invalid);
    expect(error).toHaveBeenCalledOnce();
    expect(auth.accessToken()).toBeNull();
    expect(auth.authenticated()).toBe(false);
  });

  it('does not retry or redirect a failed login verification', () => {
    const { auth, navigate, start } = setup();
    const { profile, error } = start();
    profile.flush({}, { status: 401, statusText: 'Denied' });
    expect(error).toHaveBeenCalledOnce();
    expect(navigate).not.toHaveBeenCalled();
    expect(auth.user()).toBeNull();
  });

  it('ignores late completion after logout', () => {
    const { auth, start } = setup();
    const { profile, error } = start();
    auth.logout();
    profile.flush(user);
    expect(error).toHaveBeenCalledOnce();
    expect(auth.user()).toBeNull();
  });

  it('does not forward a token outside the configured protected API', () => {
    const { client, http, start } = setup();
    start().profile.flush(user);
    for (const url of [
      login,
      login + '?x=1',
      login + '/',
      login + ';param=1',
      origin + '/api//auth/login',
      origin + '/actuator/health',
      origin + '/api/../public',
      origin + '.evil.test/api/auth/me',
      origin + '@evil.test/api/auth/me',
      'https://outside.example/api/records',
      '/api/auth/me',
    ]) {
      client.get(url).subscribe();
      const req = http.expectOne(url);
      expect(req.request.headers.has('Authorization')).toBe(false);
      req.flush({});
    }
  });

  it('propagates simultaneous 401s with one redirect and no retry', () => {
    const { auth, client, http, navigate, start } = setup();
    const { token, profile } = start();
    profile.flush(user);
    const error = vi.fn();
    const url = origin + '/api/protected';
    client.get(url).subscribe({ error });
    client.get(url).subscribe({ error });
    const requests = http.match(url);
    expect(requests).toHaveLength(2);
    for (const req of requests) {
      expect(req.request.headers.get('Authorization')).toBe('Bearer ' + token);
      req.flush({}, { status: 401, statusText: 'Unauthorized' });
    }
    expect(error).toHaveBeenCalledTimes(2);
    expect(navigate).toHaveBeenCalledExactlyOnceWith('/login', { replaceUrl: true });
    expect(auth.accessToken()).toBeNull();
    expect(auth.user()).toBeNull();
  });

  it('retains a new login after a stale 401 and does not clear on 403', () => {
    const { auth, client, http, start } = setup();
    start().profile.flush(user);
    const error = vi.fn();
    client.get(me).subscribe({ error });
    const stale = http.expectOne(me);
    auth.logout();
    expect(auth.accessToken()).toBeNull();
    start().profile.flush(user);
    stale.flush({}, { status: 401, statusText: 'Unauthorized' });
    client.get(me).subscribe({ error });
    http.expectOne(me).flush({}, { status: 403, statusText: 'Forbidden' });
    expect(error).toHaveBeenCalledTimes(2);
    expect(auth.authenticated()).toBe(true);
  });

  it('clears memory on the server-provided expiry deadline', () => {
    vi.useFakeTimers();
    const { auth, start, navigate } = setup();
    start().profile.flush(user);
    vi.advanceTimersByTime(1800000);
    expect(auth.sessionEnded()).toBe(true);
    expect(auth.user()).toBeNull();
    expect(auth.accessToken()).toBeNull();
    expect(navigate).toHaveBeenCalledOnce();
  });

  it('never sends credentials or schedules a session on the server', () => {
    const { auth, http } = setup('server');
    const error = vi.fn();
    auth.login({ username: user.username, password: crypto.randomUUID() }).subscribe({ error });
    http.expectNone(login);
    expect(error).toHaveBeenCalledOnce();
    expect(auth.hasSession()).toBe(false);
  });
});
