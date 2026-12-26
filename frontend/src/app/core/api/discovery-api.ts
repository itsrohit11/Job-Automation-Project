import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  DiscoveryRunDetail,
  DiscoveryRunSummary,
  JobDetail,
  JobQuery,
  JobSummary,
  PageDto,
  ScheduleRunView,
  ScheduleUpdate,
  ScheduleView,
  SourceInfo,
  WatchlistCreate,
  WatchlistEntry,
} from '../models';
import { silently } from '../http-interceptors';

/** Builds query parameters, leaving out everything that is empty. */
export function toParams(values: Record<string, string | number | boolean | null | undefined>): HttpParams {
  let params = new HttpParams();
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined && value !== null && value !== '') params = params.set(key, String(value));
  }
  return params;
}

@Injectable({ providedIn: 'root' })
export class DiscoveryApi {
  private readonly http = inject(HttpClient);

  /** `silent`: the screen shows a failure itself, so no toast. The same for the other reading calls below. */
  jobs(query: JobQuery, silent = false): Observable<PageDto<JobSummary>> {
    return this.http.get<PageDto<JobSummary>>('/api/v1/jobs', { params: toParams({ ...query }), ...silently(silent) });
  }

  /** A failure is shown where the job would be, so it raises no toast. */
  job(id: string): Observable<JobDetail> {
    return this.http.get<JobDetail>(`/api/v1/jobs/${encodeURIComponent(id)}`, silently());
  }

  watchlist(silent = false): Observable<WatchlistEntry[]> {
    return this.http.get<WatchlistEntry[]>('/api/v1/watchlist', silently(silent));
  }

  addCompany(request: WatchlistCreate): Observable<WatchlistEntry> {
    return this.http.post<WatchlistEntry>('/api/v1/watchlist', request);
  }

  updateCompany(id: string, request: { name: string; enabled: boolean; notes: string | null }): Observable<WatchlistEntry> {
    return this.http.put<WatchlistEntry>(`/api/v1/watchlist/${encodeURIComponent(id)}`, request);
  }

  deleteCompany(id: string, deleteJobs: boolean): Observable<void> {
    return this.http.delete<void>(`/api/v1/watchlist/${encodeURIComponent(id)}`, { params: toParams({ deleteJobs }) });
  }

  startRun(): Observable<DiscoveryRunSummary> {
    return this.http.post<DiscoveryRunSummary>('/api/v1/discovery/runs', null);
  }

  runs(page: number, size: number, silent = false): Observable<PageDto<DiscoveryRunSummary>> {
    return this.http.get<PageDto<DiscoveryRunSummary>>('/api/v1/discovery/runs', { params: toParams({ page, size }), ...silently(silent) });
  }

  run(id: string): Observable<DiscoveryRunDetail> {
    return this.http.get<DiscoveryRunDetail>(`/api/v1/discovery/runs/${encodeURIComponent(id)}`);
  }

  sources(): Observable<SourceInfo[]> {
    return this.http.get<SourceInfo[]>('/api/v1/sources');
  }
}

@Injectable({ providedIn: 'root' })
export class SchedulerApi {
  private readonly http = inject(HttpClient);

  schedules(silent = false): Observable<ScheduleView[]> {
    return this.http.get<ScheduleView[]>('/api/v1/schedules', silently(silent));
  }

  update(id: string, request: ScheduleUpdate): Observable<ScheduleView> {
    return this.http.put<ScheduleView>(`/api/v1/schedules/${encodeURIComponent(id)}`, request);
  }

  runNow(id: string): Observable<ScheduleRunView> {
    return this.http.post<ScheduleRunView>(`/api/v1/schedules/${encodeURIComponent(id)}/run-now`, null);
  }

  history(page: number, size: number): Observable<PageDto<ScheduleRunView>> {
    return this.http.get<PageDto<ScheduleRunView>>('/api/v1/schedules/runs', { params: toParams({ page, size }) });
  }
}
