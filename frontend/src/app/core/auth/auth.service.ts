import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { EMPTY, Observable, catchError, finalize, map, of, shareReplay, switchMap, tap, throwError } from 'rxjs';
import { SILENT_ERRORS } from '../http-interceptors';
import { AuthTokens, UserInfo } from '../models';

const REFRESH_KEY = 'ja.refreshToken';
const SILENT = () => new HttpContext().set(SILENT_ERRORS, true);

/** Auth endpoints never carry a Bearer token and never trigger the refresh-and-retry logic. */
export function isAuthEndpoint(url: string): boolean {
  return ['/api/v1/auth/login', '/api/v1/auth/refresh', '/api/v1/auth/logout'].some((p) => url === p || url.startsWith(p + '?'));
}

/** Accepts only in-app paths, so a crafted ?returnUrl= can never send the user to another site. */
export function safeReturnUrl(value: string | null | undefined): string {
  return value && value.startsWith('/') && !value.startsWith('//') && !value.includes('\\') ? value : '/';
}

/**
 * Sign-in state.
 *  - The access token (30 min) lives only in memory.
 *  - The refresh token is kept in sessionStorage: it survives a page reload but not closing the tab, and the
 *    server rotates it on every use. (Trade-off recorded in docs/DECISION_LOG.md.)
 *  - Tokens are never logged.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private accessToken: string | null = null;
  private refreshing$: Observable<string> | null = null;
  private restoring$: Observable<boolean> | null = null;

  private readonly _user = signal<UserInfo | null>(null);
  readonly user = this._user.asReadonly();
  readonly isAuthenticated = computed(() => this._user() !== null);

  token(): string | null {
    return this.accessToken;
  }

  hasRefreshToken(): boolean {
    return this.readRefreshToken() !== null;
  }

  login(username: string, password: string): Observable<UserInfo> {
    return this.http.post<AuthTokens>('/api/v1/auth/login', { username, password }, { context: SILENT() }).pipe(
      tap((t) => this.storeTokens(t)),
      switchMap(() => this.loadUser()),
    );
  }

  /** One refresh at a time: parallel requests that all got a 401 share a single rotation. */
  refresh(): Observable<string> {
    if (this.refreshing$) return this.refreshing$;
    const refreshToken = this.readRefreshToken();
    if (!refreshToken) return throwError(() => new Error('No refresh token'));
    this.refreshing$ = this.http.post<AuthTokens>('/api/v1/auth/refresh', { refreshToken }, { context: SILENT() }).pipe(
      tap((t) => this.storeTokens(t)),
      map((t) => t.accessToken),
      catchError((err) => {
        this.clear();
        return throwError(() => err);
      }),
      finalize(() => (this.refreshing$ = null)),
      shareReplay({ bufferSize: 1, refCount: false }),
    );
    return this.refreshing$;
  }

  /** Route guard helper: true when signed in, or when a stored refresh token can be exchanged for a session. */
  restoreSession(): Observable<boolean> {
    if (this._user()) return of(true);
    if (this.restoring$) return this.restoring$;
    if (!this.hasRefreshToken()) return of(false);
    this.restoring$ = this.refresh().pipe(
      switchMap(() => this.loadUser()),
      map(() => true),
      catchError(() => of(false)),
      finalize(() => (this.restoring$ = null)),
      shareReplay({ bufferSize: 1, refCount: false }),
    );
    return this.restoring$;
  }

  /** Signs out on the server (best effort) and locally, then shows the login page. */
  logout(): Observable<void> {
    const refreshToken = this.readRefreshToken();
    this.clear();
    const done = () => void this.router.navigate(['/login']);
    if (!refreshToken) {
      done();
      return EMPTY;
    }
    return this.http.post<void>('/api/v1/auth/logout', { refreshToken }, { context: SILENT() }).pipe(
      catchError(() => EMPTY),
      finalize(done),
    );
  }

  /** The server rejected our credentials for good: forget the session and ask the user to sign in again. */
  expire(): void {
    this.clear();
    if (!this.router.url.startsWith('/login')) {
      void this.router.navigate(['/login'], { queryParams: { returnUrl: this.router.url, reason: 'expired' } });
    }
  }

  private loadUser(): Observable<UserInfo> {
    return this.http.get<UserInfo>('/api/v1/auth/me', { context: SILENT() }).pipe(tap((u) => this._user.set(u)));
  }

  private storeTokens(t: AuthTokens): void {
    this.accessToken = t.accessToken;
    this.writeRefreshToken(t.refreshToken);
  }

  private clear(): void {
    this.accessToken = null;
    this._user.set(null);
    this.writeRefreshToken(null);
  }

  private readRefreshToken(): string | null {
    try {
      return sessionStorage.getItem(REFRESH_KEY);
    } catch {
      return null;
    }
  }

  private writeRefreshToken(value: string | null): void {
    try {
      if (value === null) sessionStorage.removeItem(REFRESH_KEY);
      else sessionStorage.setItem(REFRESH_KEY, value);
    } catch {
      // storage unavailable: the user simply has to sign in again after a reload
    }
  }
}
