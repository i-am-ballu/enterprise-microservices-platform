import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NavigationEnd, provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { filter, firstValueFrom } from 'rxjs';
import { App } from './app';
import { routes } from './app.routes';
import { API_ORIGIN, User } from './core/api';
import { authInterceptor } from './core/auth.interceptor';
import { AuthService } from './core/auth.service';
import { Login } from './features/login/login';

describe('Workspace navigation', () => {
  let auth: AuthService;
  let router: Router;
  let http: HttpTestingController;
  let origin: string;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    auth = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
    http = TestBed.inject(HttpTestingController);
    origin = TestBed.inject(API_ORIGIN);
  });
  afterEach(() => http.verify());

  it('creates the standalone app', () => {
    expect(TestBed.createComponent(App).componentInstance).toBeTruthy();
  });

  it('redirects a fresh dashboard visit to sign in', async () => {
    const harness = await RouterTestingHarness.create('/dashboard');
    expect(router.url).toBe('/login');
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toContain('Welcome back');
  });

  it('redirects a fresh role URL to sign in', async () => {
    await RouterTestingHarness.create('/finance');
    expect(router.url).toBe('/login');
  });

  it('verifies the form login before navigation and clears the workspace on sign out', async () => {
    const harness = await RouterTestingHarness.create('/login');
    const login = harness.routeDebugElement!.componentInstance as Login;
    const root = harness.routeNativeElement!;
    const user = {
      userId: 9,
      username: 'operator',
      displayName: 'Operator',
      active: true,
      roles: ['PROCUREMENT_EXECUTIVE'],
    };
    const navigated = () =>
      firstValueFrom(router.events.pipe(filter((event) => event instanceof NavigationEnd)));
    login.form.setValue({ username: user.username, password: crypto.randomUUID() });
    root.querySelector<HTMLButtonElement>('[aria-label="Show password"]')!.click();
    harness.detectChanges();
    expect(root.querySelector<HTMLInputElement>('#password')!.type).toBe('text');
    root.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    http
      .expectOne(origin + '/api/auth/login')
      .flush({ user, accessToken: crypto.randomUUID(), tokenType: 'Bearer', expiresIn: 1800 });
    expect(auth.user()).toBeNull();
    const signedIn = navigated();
    http.expectOne(origin + '/api/auth/me').flush(user);
    await signedIn;
    harness.detectChanges();
    expect(router.url).toBe('/dashboard');
    const signedOut = navigated();
    harness.routeNativeElement!.querySelector<HTMLButtonElement>('.logout')!.click();
    await signedOut;
    harness.detectChanges();
    expect(router.url).toBe('/login');
    expect(auth.accessToken()).toBeNull();
    expect(auth.user()).toBeNull();
    expect(harness.routeNativeElement!.querySelector<HTMLInputElement>('#password')!.value).toBe(
      '',
    );
  });

  it('shows only assigned guides and guards direct links', async () => {
    const harness = await RouterTestingHarness.create();
    const user: User = {
      userId: 7,
      username: 'test',
      displayName: 'Test Operator',
      active: true,
      roles: ['WAREHOUSE_MANAGER'],
    };
    auth.login({ username: user.username, password: crypto.randomUUID() }).subscribe();
    http
      .expectOne(origin + '/api/auth/login')
      .flush({ user, accessToken: crypto.randomUUID(), tokenType: 'Bearer', expiresIn: 1800 });
    http.expectOne(origin + '/api/auth/me').flush(user);
    await harness.navigateByUrl('/login');
    expect(router.url).toBe('/dashboard');
    const root = harness.routeNativeElement!;
    expect(root.textContent).toContain(user.displayName);
    expect(root.querySelector('nav a[href="/warehouse"]')).toBeTruthy();
    expect(root.querySelector('nav a[href="/finance"]')).toBeNull();
    await harness.navigateByUrl('/warehouse');
    expect(router.url).toBe('/warehouse');
    await harness.navigateByUrl('/finance');
    expect(router.url).toBe('/access-denied');
    expect(root.textContent).toContain('Access denied');
  });

  it('blocks duplicate submits and displays rate limiting feedback', () => {
    const fixture = TestBed.createComponent(Login);
    const page = fixture.componentInstance;
    page.submit();
    expect(page.form.invalid).toBe(true);
    page.form.setValue({ username: 'test', password: crypto.randomUUID() });
    page.submit();
    page.submit();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[type="submit"]').disabled).toBe(true);
    http
      .expectOne(origin + '/api/auth/login')
      .flush({ error: 'LOGIN_RATE_LIMITED' }, { status: 429, statusText: 'Limited' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role=alert]').textContent).toContain(
      'Wait a minute',
    );
    expect(page.loading()).toBe(false);
  });

  it.each([
    [401, 'incorrect'],
    [403, 'Access denied'],
    [503, 'Unable to reach'],
  ] as const)('displays a safe message for HTTP %i', (status, message) => {
    const fixture = TestBed.createComponent(Login);
    const page = fixture.componentInstance;
    page.form.setValue({ username: 'test', password: crypto.randomUUID() });
    page.submit();
    http
      .expectOne(origin + '/api/auth/login')
      .flush({ message: 'private' }, { status, statusText: 'Failure' });
    expect(page.error()).toContain(message);
    expect(page.error()).not.toContain('private');
    expect(auth.user()).toBeNull();
  });
});
