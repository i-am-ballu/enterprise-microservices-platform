import { isPlatformBrowser } from '@angular/common';
import { HttpClient, HttpContext, HttpContextToken } from '@angular/common/http';
import { DestroyRef, Injectable, PLATFORM_ID, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, defer, map, switchMap } from 'rxjs';
import { API_ORIGIN, Credentials, LoginResponse, User, validUser } from './api';

// Only the verification request can use an unconfirmed login token.
export const verificationToken = new HttpContextToken<string | null>(() => null);
const options = {
  transferCache: false,
  redirect: 'error',
  credentials: 'omit',
  timeout: 15000,
} as const;

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly browser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly endpoint = inject(API_ORIGIN) + '/api/auth';
  private readonly identity = signal<User | null>(null);
  readonly user = this.identity.asReadonly();
  readonly authenticated = computed(() => !!this.user());

  private readonly ended = signal(false);
  readonly sessionEnded = this.ended.asReadonly();
  private token: string | null = null;
  private deadline = 0;
  private timer?: ReturnType<typeof setTimeout>;
  private generation = 0;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.reset());
  }

  login(credentials: Credentials): Observable<User> {
    return defer(() => {
      if (!this.browser || this.user()) throw new Error('Sign-in unavailable');
      this.ended.set(false);
      const generation = ++this.generation;
      return this.http.post<LoginResponse>(this.endpoint + '/login', credentials, options).pipe(
        switchMap((response) => {
          if (
            generation !== this.generation ||
            response?.tokenType !== 'Bearer' ||
            typeof response.accessToken !== 'string' ||
            !/^[A-Za-z0-9_.-]+$/.test(response.accessToken) ||
            !Number.isSafeInteger(response.expiresIn) ||
            response.expiresIn <= 0 ||
            !validUser(response.user)
          ) {
            throw new Error('Invalid login response');
          }
          const deadline = Date.now() + response.expiresIn * 1000;
          const context = new HttpContext().set(verificationToken, response.accessToken);
          return this.http.get<User>(this.endpoint + '/me', { ...options, context }).pipe(
            map((user) => {
              if (
                generation !== this.generation ||
                Date.now() >= deadline ||
                !this.sameAccount(user, response.user)
              ) {
                throw new Error('Session verification failed');
              }
              this.token = response.accessToken;
              this.deadline = deadline;
              this.identity.set(user);
              this.scheduleExpiry();
              return user;
            }),
          );
        }),
      );
    });
  }

  currentUser(): Observable<User> {
    return defer(() => {
      const account = this.user();
      const generation = this.generation;
      if (!account || !this.accessToken()) throw new Error('No session');
      return this.http.get<User>(this.endpoint + '/me', options).pipe(
        map((user) => {
          if (generation !== this.generation) throw new Error('Session changed');
          if (!this.sameAccount(user, account)) {
            this.logout();
            throw new Error('Invalid account');
          }
          this.identity.set(user);
          return user;
        }),
      );
    });
  }

  accessToken(): string | null {
    if (this.token && Date.now() >= this.deadline) this.expire();
    return this.token;
  }

  hasSession(): boolean {
    if (this.token && Date.now() >= this.deadline) {
      this.ended.set(true);
      this.reset();
    }
    return this.authenticated();
  }

  unauthorized(token: string): void {
    if (token === this.token) this.expire();
  }

  private expire(): void {
    this.ended.set(true);
    this.logout();
  }

  logout(): void {
    const redirect = !!this.token;
    this.reset();
    if (redirect) void this.router.navigateByUrl('/login', { replaceUrl: true });
  }

  private sameAccount(user: User, expected: User): boolean {
    return (
      validUser(user) && user.userId === expected.userId && user.username === expected.username
    );
  }

  private scheduleExpiry(): void {
    const remaining = this.deadline - Date.now();
    if (remaining <= 0) this.expire();
    else this.timer = setTimeout(() => this.scheduleExpiry(), Math.min(remaining, 2147483647));
  }

  private reset(): void {
    this.generation++;
    clearTimeout(this.timer);
    this.identity.set(null);
    this.token = null;
    this.deadline = 0;
  }
}
