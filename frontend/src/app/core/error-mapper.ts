import { HttpErrorResponse } from '@angular/common/http';

/** Backend standard error body (see docs/API_DOCUMENTATION.md). */
interface ApiErrorBody {
  message?: string;
  code?: string;
  correlationId?: string;
  details?: string[];
}

export interface UiError {
  readonly status: number;
  readonly message: string;
  readonly correlationId?: string;
  readonly retryable: boolean;
  /** Field-level messages from a 400 response, e.g. "email: must be a well-formed email address". */
  readonly details: readonly string[];
}

/**
 * Converts an HTTP failure into a message a person can act on. Technical detail stays in the
 * backend logs; the correlation id is surfaced so the matching log entry can be found.
 */
export function mapHttpError(err: HttpErrorResponse): UiError {
  const body: ApiErrorBody | undefined =
    err.error && typeof err.error === 'object' ? (err.error as ApiErrorBody) : undefined;
  const correlationId = err.headers?.get('X-Correlation-Id') ?? body?.correlationId ?? undefined;
  const status = err.status;
  const details = Array.isArray(body?.details) ? body.details.filter((d): d is string => typeof d === 'string') : [];

  if (status === 0) {
    return { status, correlationId, details, retryable: true, message: 'Cannot reach the server. Check that the API gateway is running.' };
  }
  if (status === 401) {
    // Sign-in problems carry their own explanation (wrong password, locked account); anything else is an expired session.
    const own = body?.code === 'INVALID_CREDENTIALS' || body?.code === 'ACCOUNT_LOCKED';
    return { status, correlationId, details, retryable: false, message: own && body?.message ? body.message : 'Your session has expired. Please sign in again.' };
  }
  if (status === 429) {
    return { status, correlationId, details, retryable: true, message: body?.message ?? 'Too many attempts. Please wait a moment and try again.' };
  }
  if (status === 403) {
    return { status, correlationId, details, retryable: false, message: 'You do not have permission to do that.' };
  }
  if (status === 404) {
    return { status, correlationId, details, retryable: false, message: body?.message ?? 'The requested item was not found.' };
  }
  if (status === 408 || status === 504) {
    return { status, correlationId, details, retryable: true, message: 'The request timed out. Please try again.' };
  }
  if (status >= 500) {
    return { status, correlationId, details, retryable: true, message: 'The server hit an unexpected problem. Please try again shortly.' };
  }
  if (status === 400 && details.length > 0) {
    const shown = details.slice(0, 3).join('; ');
    return { status, correlationId, details, retryable: false, message: `Please correct: ${shown}${details.length > 3 ? ` (and ${details.length - 3} more)` : ''}` };
  }
  return { status, correlationId, details, retryable: false, message: body?.message ?? 'The request could not be completed.' };
}
