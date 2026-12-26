import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** CRUD against one profile section, e.g. /api/v1/profile/education. */
export interface SectionApi<T> {
  list(): Observable<T[]>;
  create(item: T): Observable<T>;
  update(id: string, item: T): Observable<T>;
  remove(id: string): Observable<void>;
}

export function sectionApi<T>(http: HttpClient, section: string): SectionApi<T> {
  const base = `/api/v1/profile/${section}`;
  return {
    list: () => http.get<T[]>(base),
    create: (item) => http.post<T>(base, item),
    update: (id, item) => http.put<T>(`${base}/${encodeURIComponent(id)}`, item),
    remove: (id) => http.delete<void>(`${base}/${encodeURIComponent(id)}`),
  };
}
