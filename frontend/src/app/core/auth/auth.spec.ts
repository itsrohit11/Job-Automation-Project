import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { correlationIdInterceptor, errorInterceptor } from '../http-interceptors';
import { NotificationService } from '../notification.service';
import { authInterceptor } from './auth.interceptor';
import { AuthService, isAuthEndpoint, safeReturnUrl } from './auth.service';

const tokens = (n: number) => ({ accessToken: `access-${n}`, refreshToken: `refresh-${n}`, tokenType: 'Bearer', expiresIn: 1800 });
const user = { id: 'u1', username: 'admin', role: 'ADMIN' };

describe('authentication', () => {
  let auth: AuthService;
  let http: HttpClient;
  let ctrl: HttpTestingController;
  let router: Router;
  let notifications: NotificationService;

  beforeEach(() => {
    sessionStorage.clear();
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([correlationIdInterceptor, errorInterceptor, authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpClient);
    ctrl = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    notifications = TestBed.inject(NotificationService);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
  });

  afterEach(() => {
    ctrl.verify();
    vi.restoreAllMocks();
    sessionStorage.clear();
  });

  function signIn(): void {
    auth.login('admin', 'pw').subscribe();
    ctrl.expectOne('/api/v1/auth/login').flush(tokens(1));
    ctrl.expectOne('/api/v1/auth/me').flush(user);
  }

  it('signs in: access token only in memory, refresh token in session storage, user loaded', () => {
    signIn();
    expect(auth.token()).toBe('access-1');
    expect(sessionStorage.getItem('ja.refreshToken')).toBe('refresh-1');
    expect(localStorage.length).toBe(0);
    expect(auth.user()?.username).toBe('admin');
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('sends the password only to the login endpoint and no Bearer header there', () => {
    auth.login('admin', 'pw').subscribe();
    const req = ctrl.expectOne('/api/v1/auth/login');
    expect(req.request.headers.has('Authorization')).toBe(false);
    expect(req.request.body).toEqual({ username: 'admin', password: 'pw' });
    req.flush(tokens(1));
    ctrl.expectOne('/api/v1/auth/me').flush(user);
  });

  it('a failed sign-in shows no toast (the login page explains it) and stores nothing', () => {
    let status = 0;
    auth.login('admin', 'bad').subscribe({ error: (e) => (status = e.status) });
    ctrl.expectOne('/api/v1/auth/login').flush({ code: 'INVALID_CREDENTIALS', message: 'Invalid username or password' }, { status: 401, statusText: 'Unauthorized' });
    expect(status).toBe(401);
    expect(notifications.toasts().length).toBe(0);
    expect(auth.token()).toBeNull();
    expect(sessionStorage.getItem('ja.refreshToken')).toBeNull();
  });

  it('adds the Bearer token to /api calls but not to other URLs', () => {
    signIn();
    http.get('/api/v1/profile').subscribe();
    expect(ctrl.expectOne('/api/v1/profile').request.headers.get('Authorization')).toBe('Bearer access-1');
    http.get('/actuator/health').subscribe();
    expect(ctrl.expectOne('/actuator/health').request.headers.has('Authorization')).toBe(false);
  });

  it('on 401 refreshes once and repeats the request with the new token (no error toast)', () => {
    signIn();
    let body: unknown;
    http.get('/api/v1/profile').subscribe((b) => (body = b));
    ctrl.expectOne('/api/v1/profile').flush({}, { status: 401, statusText: 'Unauthorized' });
    const refresh = ctrl.expectOne('/api/v1/auth/refresh');
    expect(refresh.request.body).toEqual({ refreshToken: 'refresh-1' });
    refresh.flush(tokens(2));
    const retry = ctrl.expectOne('/api/v1/profile');
    expect(retry.request.headers.get('Authorization')).toBe('Bearer access-2');
    retry.flush({ ok: true });
    expect(body).toEqual({ ok: true });
    expect(sessionStorage.getItem('ja.refreshToken')).toBe('refresh-2');
    expect(notifications.toasts().length).toBe(0);
  });

  it('several parallel 401s share ONE refresh (the server rotates the token, a second use would revoke the session)', () => {
    signIn();
    http.get('/api/v1/profile').subscribe();
    http.get('/api/v1/preferences').subscribe();
    ctrl.expectOne('/api/v1/profile').flush({}, { status: 401, statusText: 'Unauthorized' });
    ctrl.expectOne('/api/v1/preferences').flush({}, { status: 401, statusText: 'Unauthorized' });
    ctrl.expectOne('/api/v1/auth/refresh').flush(tokens(2)); // expectOne fails if there were two
    ctrl.expectOne('/api/v1/profile').flush({});
    ctrl.expectOne('/api/v1/preferences').flush({});
  });

  it('when the refresh token is rejected the session is dropped and the login page is shown', () => {
    signIn();
    let failed = false;
    http.get('/api/v1/profile').subscribe({ error: () => (failed = true) });
    ctrl.expectOne('/api/v1/profile').flush({}, { status: 401, statusText: 'Unauthorized' });
    ctrl.expectOne('/api/v1/auth/refresh').flush({ code: 'REFRESH_TOKEN_REUSED' }, { status: 401, statusText: 'Unauthorized' });
    expect(failed).toBe(true);
    expect(auth.isAuthenticated()).toBe(false);
    expect(auth.token()).toBeNull();
    expect(sessionStorage.getItem('ja.refreshToken')).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], expect.objectContaining({ queryParams: expect.objectContaining({ reason: 'expired' }) }));
  });

  it('a 403 does not trigger a refresh', () => {
    signIn();
    http.get('/api/v1/profile').subscribe({ error: () => undefined });
    ctrl.expectOne('/api/v1/profile').flush({}, { status: 403, statusText: 'Forbidden' });
    ctrl.expectNone('/api/v1/auth/refresh');
  });

  it('restoreSession: false without a token, otherwise exchanges the stored refresh token', () => {
    let result: boolean | undefined;
    auth.restoreSession().subscribe((v) => (result = v));
    expect(result).toBe(false);

    sessionStorage.setItem('ja.refreshToken', 'refresh-9');
    auth.restoreSession().subscribe((v) => (result = v));
    ctrl.expectOne('/api/v1/auth/refresh').flush(tokens(3));
    ctrl.expectOne('/api/v1/auth/me').flush(user);
    expect(result).toBe(true);
    expect(auth.user()?.id).toBe('u1');
  });

  it('restoreSession: an expired stored token means "not signed in" and is removed', () => {
    sessionStorage.setItem('ja.refreshToken', 'old');
    let result: boolean | undefined;
    auth.restoreSession().subscribe((v) => (result = v));
    ctrl.expectOne('/api/v1/auth/refresh').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(result).toBe(false);
    expect(sessionStorage.getItem('ja.refreshToken')).toBeNull();
  });

  it('logout revokes the refresh token on the server and clears the session at once', () => {
    signIn();
    auth.logout().subscribe();
    expect(auth.isAuthenticated()).toBe(false);
    expect(sessionStorage.getItem('ja.refreshToken')).toBeNull();
    const req = ctrl.expectOne('/api/v1/auth/logout');
    expect(req.request.body).toEqual({ refreshToken: 'refresh-1' });
    req.flush(null, { status: 204, statusText: 'No Content' });
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  it('logout still signs out locally when the server cannot be reached', () => {
    signIn();
    auth.logout().subscribe();
    ctrl.expectOne('/api/v1/auth/logout').flush(null, { status: 0, statusText: 'Unknown' });
    expect(auth.isAuthenticated()).toBe(false);
    expect(notifications.toasts().length).toBe(0);
  });
});

describe('auth helpers', () => {
  it('recognises the endpoints that must not carry a token', () => {
    expect(isAuthEndpoint('/api/v1/auth/login')).toBe(true);
    expect(isAuthEndpoint('/api/v1/auth/refresh')).toBe(true);
    expect(isAuthEndpoint('/api/v1/auth/logout')).toBe(true);
    expect(isAuthEndpoint('/api/v1/auth/me')).toBe(false);
  });

  it('only allows in-app return URLs', () => {
    expect(safeReturnUrl('/profile')).toBe('/profile');
    expect(safeReturnUrl('/preferences?tab=1')).toBe('/preferences?tab=1');
    expect(safeReturnUrl(null)).toBe('/');
    expect(safeReturnUrl('https://evil.example')).toBe('/');
    expect(safeReturnUrl('//evil.example')).toBe('/');
    expect(safeReturnUrl('/\\evil.example')).toBe('/');
  });
});
