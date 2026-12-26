import { TestBed } from '@angular/core/testing';
import { NotificationService } from './notification.service';

describe('NotificationService', () => {
  let service: NotificationService;

  beforeEach(() => {
    vi.useFakeTimers();
    service = TestBed.inject(NotificationService);
  });

  afterEach(() => vi.useRealTimers());

  it('adds and dismisses toasts', () => {
    const id = service.show('info', 'hello');
    expect(service.toasts().map((t) => t.message)).toEqual(['hello']);
    service.dismiss(id);
    expect(service.toasts()).toEqual([]);
  });

  it('auto-dismisses after the timeout', () => {
    service.error('boom');
    expect(service.toasts().length).toBe(1);
    vi.advanceTimersByTime(8001);
    expect(service.toasts().length).toBe(0);
  });
});
