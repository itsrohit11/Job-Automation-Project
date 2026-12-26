import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';
import { AuthService, isAuthEndpoint } from './auth.service';

const withToken = <T>(req: HttpRequest<T>, token: string | null): HttpRequest<T> =>
  token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;

/**
 * Adds the access token to /api calls. On a 401 it refreshes the token once and repeats the request; if that
 * does not work either, the session is dropped and the login page is shown. Place it AFTER the error
 * interceptor so a successful retry never shows an error toast.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith('/api/') || isAuthEndpoint(req.url)) {
    return next(req);
  }
  const auth = inject(AuthService);
  return next(withToken(req, auth.token())).pipe(
    catchError((err: unknown) => {
      if (!(err instanceof HttpErrorResponse) || err.status !== 401) {
        return throwError(() => err);
      }
      if (!auth.hasRefreshToken()) {
        auth.expire();
        return throwError(() => err);
      }
      return auth.refresh().pipe(
        switchMap((token) => next(withToken(req, token))),
        catchError((refreshErr: unknown) => {
          auth.expire();
          return throwError(() => (refreshErr instanceof HttpErrorResponse && refreshErr.status !== 401 ? refreshErr : err));
        }),
      );
    }),
  );
};
