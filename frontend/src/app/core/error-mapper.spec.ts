import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { mapHttpError } from './error-mapper';

function err(status: number, body?: unknown, headers?: Record<string, string>): HttpErrorResponse {
  return new HttpErrorResponse({ status, error: body, headers: new HttpHeaders(headers ?? {}) });
}

describe('mapHttpError', () => {
  it('explains an unreachable server (status 0) and marks it retryable', () => {
    const ui = mapHttpError(err(0));
    expect(ui.message).toContain('Cannot reach the server');
    expect(ui.retryable).toBe(true);
  });

  it('maps 401 and 403 to session / permission messages', () => {
    expect(mapHttpError(err(401)).message).toContain('session has expired');
    expect(mapHttpError(err(403)).message).toContain('permission');
  });

  it('keeps the explanation of a failed sign-in instead of "session expired"', () => {
    expect(mapHttpError(err(401, { code: 'INVALID_CREDENTIALS', message: 'Invalid username or password' })).message).toBe('Invalid username or password');
    expect(mapHttpError(err(429, { code: 'ACCOUNT_LOCKED', message: 'Try again in about 12 minutes.' })).message).toContain('12 minutes');
    expect(mapHttpError(err(401, { code: 'UNAUTHORIZED', message: 'Full authentication is required' })).message).toContain('session has expired');
  });

  it('lists the first field errors of a validation failure', () => {
    const ui = mapHttpError(err(400, { code: 'VALIDATION_FAILED', message: 'Request validation failed', details: ['email: invalid', 'phone: too long', 'city: too long', 'country: too long'] }));
    expect(ui.details.length).toBe(4);
    expect(ui.message).toBe('Please correct: email: invalid; phone: too long; city: too long (and 1 more)');
  });

  it('maps timeouts to a retryable message', () => {
    expect(mapHttpError(err(504)).retryable).toBe(true);
    expect(mapHttpError(err(408)).retryable).toBe(true);
  });

  it('hides technical detail of 5xx errors', () => {
    const ui = mapHttpError(err(500, { message: 'NullPointerException at com.x.Y' }));
    expect(ui.message).not.toContain('NullPointerException');
    expect(ui.retryable).toBe(true);
  });

  it('shows the backend message for 4xx validation errors', () => {
    expect(mapHttpError(err(400, { message: 'Salary range is invalid' })).message).toBe('Salary range is invalid');
  });

  it('prefers the correlation id header, falls back to the body', () => {
    expect(mapHttpError(err(500, { correlationId: 'body-id' }, { 'X-Correlation-Id': 'header-id' })).correlationId).toBe('header-id');
    expect(mapHttpError(err(500, { correlationId: 'body-id' })).correlationId).toBe('body-id');
  });
});
