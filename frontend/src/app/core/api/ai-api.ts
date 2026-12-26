import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AiStatus, AiUsage, AnalysisDetail, AnalysisQuery, AnalysisSummary, PageDto } from '../models';
import { silently } from '../http-interceptors';
import { toParams } from './discovery-api';

@Injectable({ providedIn: 'root' })
export class AiApi {
  private readonly http = inject(HttpClient);

  /** Failures of the reading calls are shown by the screen itself, so they raise no toast. */
  analyses(query: AnalysisQuery): Observable<PageDto<AnalysisSummary>> {
    return this.http.get<PageDto<AnalysisSummary>>('/api/v1/analyses', { params: toParams({ ...query }), ...silently() });
  }

  analysis(id: string): Observable<AnalysisDetail> {
    return this.http.get<AnalysisDetail>(`/api/v1/analyses/${encodeURIComponent(id)}`);
  }

  byJob(jobId: string): Observable<AnalysisDetail> {
    return this.http.get<AnalysisDetail>(`/api/v1/analyses/by-job/${encodeURIComponent(jobId)}`, silently());
  }

  /** Queue an analysis for a job that has none yet (or re-queue one that failed). */
  analyse(jobId: string): Observable<AnalysisSummary> {
    return this.http.post<AnalysisSummary>('/api/v1/analyses', { jobId });
  }

  /** Analyse again; the new run is paid for again. */
  requeue(id: string): Observable<AnalysisSummary> {
    return this.http.post<AnalysisSummary>(`/api/v1/analyses/${encodeURIComponent(id)}/requeue`, null);
  }

  usage(): Observable<AiUsage> {
    return this.http.get<AiUsage>('/api/v1/ai/usage', silently());
  }

  status(): Observable<AiStatus> {
    return this.http.get<AiStatus>('/api/v1/ai/status', silently());
  }
}
