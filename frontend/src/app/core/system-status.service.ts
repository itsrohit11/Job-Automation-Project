import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_ERRORS } from './http-interceptors';

export interface HealthResponse {
  status: string;
}

@Injectable({ providedIn: 'root' })
export class SystemStatusService {
  private readonly http = inject(HttpClient);

  /** Gateway health via Spring Boot Actuator. Silent: "down" is shown on the page, not as a toast. */
  gatewayHealth(): Observable<HealthResponse> {
    return this.http.get<HealthResponse>('/actuator/health', {
      context: new HttpContext().set(SILENT_ERRORS, true),
    });
  }
}
