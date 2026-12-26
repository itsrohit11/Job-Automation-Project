import { TestBed } from '@angular/core/testing';
import { HttpClient, HttpContext, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { correlationIdInterceptor, errorInterceptor, SILENT_ERRORS } from './http-interceptors';
import { NotificationService } from './notification.service';

describe('http interceptors', () => {
  let http: HttpClient;
  let ctrl: HttpTestingController;
  let notifications: NotificationService;

  beforeEach(() => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([correlationIdInterceptor, errorInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    ctrl = TestBed.inject(HttpTestingController);
    notifications = TestBed.inject(NotificationService);
  });

  afterEach(() => {
    ctrl.verify();
    vi.restoreAllMocks();
  });

  it('adds a correlation id to backend calls only', () => {
    http.get('/api/v1/jobs').subscribe();
    const backend = ctrl.expectOne('/api/v1/jobs');
    expect(backend.request.headers.get('X-Correlation-Id')).toMatch(/^[0-9a-f-]{36}$/);
    backend.flush({});

    http.get('https://example.com/data').subscribe();
    const external = ctrl.expectOne('https://example.com/data');
    expect(external.request.headers.has('X-Correlation-Id')).toBe(false);
    external.flush({});
  });

  it('shows a toast with the reference when a backend call fails', () => {
    http.get('/api/v1/jobs').subscribe({ error: () => undefined });
    ctrl.expectOne('/api/v1/jobs').flush({ correlationId: 'abc-123' }, { status: 500, statusText: 'Server Error' });
    const toasts = notifications.toasts();
    expect(toasts.length).toBe(1);
    expect(toasts[0].kind).toBe('error');
    expect(toasts[0].correlationId).toBe('abc-123');
  });

  it('leaves validation (400) and conflict (409) errors to the form that sent the data', () => {
    http.put('/api/v1/profile', {}).subscribe({ error: () => undefined });
    ctrl.expectOne('/api/v1/profile').flush({ code: 'VALIDATION_FAILED', details: ['email: invalid'] }, { status: 400, statusText: 'Bad Request' });
    http.post('/api/v1/profile/skills', {}).subscribe({ error: () => undefined });
    ctrl.expectOne('/api/v1/profile/skills').flush({ code: 'DUPLICATE_SKILL' }, { status: 409, statusText: 'Conflict' });
    expect(notifications.toasts().length).toBe(0);
  });

  it('stays silent when SILENT_ERRORS is set, but still re-throws', () => {
    let failed = false;
    http
      .get('/actuator/health', { context: new HttpContext().set(SILENT_ERRORS, true) })
      .subscribe({ error: () => (failed = true) });
    ctrl.expectOne('/actuator/health').flush(null, { status: 0, statusText: 'Unknown' });
    expect(failed).toBe(true);
    expect(notifications.toasts().length).toBe(0);
  });
});
