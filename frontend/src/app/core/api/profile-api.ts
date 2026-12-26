import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Certification, Education, Employment, ImportResult, MasterResumeDocument, Preferences, Profile, Project, Skill, SnapshotDetail, SnapshotSummary } from '../models';
import { silently } from '../http-interceptors';
import { SectionApi, sectionApi } from './section-api';

@Injectable({ providedIn: 'root' })
export class ProfileApi {
  private readonly http = inject(HttpClient);

  readonly education: SectionApi<Education> = sectionApi(this.http, 'education');
  readonly employment: SectionApi<Employment> = sectionApi(this.http, 'employment');
  readonly projects: SectionApi<Project> = sectionApi(this.http, 'projects');
  readonly certifications: SectionApi<Certification> = sectionApi(this.http, 'certifications');
  readonly skills: SectionApi<Skill> = sectionApi(this.http, 'skills');

  getProfile(silent = false): Observable<Profile> {
    return this.http.get<Profile>('/api/v1/profile', silently(silent));
  }

  saveProfile(profile: Profile): Observable<Profile> {
    return this.http.put<Profile>('/api/v1/profile', profile);
  }
}

@Injectable({ providedIn: 'root' })
export class MasterResumeApi {
  private readonly http = inject(HttpClient);

  current(): Observable<MasterResumeDocument> {
    return this.http.get<MasterResumeDocument>('/api/v1/master-resume');
  }

  snapshots(): Observable<SnapshotSummary[]> {
    return this.http.get<SnapshotSummary[]>('/api/v1/master-resume/snapshots');
  }

  snapshot(id: string): Observable<SnapshotDetail> {
    return this.http.get<SnapshotDetail>(`/api/v1/master-resume/snapshots/${encodeURIComponent(id)}`);
  }

  createSnapshot(label: string | null): Observable<SnapshotSummary> {
    return this.http.post<SnapshotSummary>('/api/v1/master-resume/snapshots', { label });
  }

  importDocument(doc: MasterResumeDocument): Observable<ImportResult> {
    return this.http.post<ImportResult>('/api/v1/master-resume/import', doc);
  }
}

@Injectable({ providedIn: 'root' })
export class PreferencesApi {
  private readonly http = inject(HttpClient);

  get(): Observable<Preferences> {
    return this.http.get<Preferences>('/api/v1/preferences');
  }

  save(preferences: Preferences): Observable<Preferences> {
    return this.http.put<Preferences>('/api/v1/preferences', preferences);
  }
}
