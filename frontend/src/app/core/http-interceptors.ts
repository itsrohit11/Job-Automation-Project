import { HttpContext, HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { mapHttpError } from './error-mapper';
import { NotificationService } from './notification.service';

/** Set on a request to suppress the automatic error toast (e.g. background health polling). */
export const SILENT_ERRORS = new HttpContextToken<boolean>(() => false);

/** Request option for screens that show a failure in place, so no toast appears as well. */
export function silently(silent = true): { context: HttpContext } {
  return { context: new HttpContext().set(SILENT_ERRORS, silent) };
}

const BACKEND_PREFIXES = ['/api', '/actuator'];

function isBackendCall(url: string): boolean {
  return BACKEND_PREFIXES.some((p) => url === p || url.startsWith(p + '/'));
}

/** Gives every backend call a correlation id so one click can be traced across all services. */
export const correlationIdInterceptor: HttpInterceptorFn = (req, next) => {
  if (!isBackendCall(req.url) || req.headers.has('X-Correlation-Id')) {
    return next(req);
  }
  return next(req.clone({ setHeaders: { 'X-Correlation-Id': crypto.randomUUID() } }));
};

/**
 * Maps failures to friendly toasts and logs a structured (secret-free) record to the console.
 * The original error is always re-thrown so callers can still react.
 */
export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const notifications = inject(NotificationService);
  return next(req).pipe(
    catchError((err: unknown) => {
      if (err instanceof HttpErrorResponse && isBackendCall(req.url)) {
        const ui = mapHttpError(err);
        // Never log headers/bodies of the request: they may contain tokens or personal data.
        console.error('[http-error]', { method: req.method, url: req.url, status: ui.status, correlationId: ui.correlationId });
        // Validation (400) and conflict (409) problems belong to the form that sent the data: it shows them next
        // to the fields, so no toast here (a toast would also be hidden behind an open dialog).
        const shownByForm = ui.status === 400 || ui.status === 409;
        if (!req.context.get(SILENT_ERRORS) && !shownByForm) {
          notifications.error(ui.message, ui.correlationId ?? req.headers.get('X-Correlation-Id') ?? undefined);
        }
      }
      return throwError(() => err);
    }),
  );
};
