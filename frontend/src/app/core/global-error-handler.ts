import { ErrorHandler, Injectable, inject } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { NotificationService } from './notification.service';

/** Catches unexpected UI errors: logs details to the console, shows a short friendly message. */
@Injectable()
export class GlobalErrorHandler implements ErrorHandler {
  private readonly notifications = inject(NotificationService);

  handleError(error: unknown): void {
    // HTTP failures are already reported by the error interceptor.
    if (error instanceof HttpErrorResponse) {
      return;
    }
    console.error('[ui-error]', error);
    this.notifications.error('Something went wrong in the application. Please refresh the page if it persists.');
  }
}
