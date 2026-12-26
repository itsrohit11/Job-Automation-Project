import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Dashboard, greeting } from './dashboard';

const page = (items: unknown[], totalItems = items.length) => ({ items, page: 0, size: 20, totalItems, totalPages: 1 });
const run = { id: 'r1', trigger: 'MANUAL', status: 'SUCCEEDED', startedAt: new Date(Date.now() - 2 * 3600_000).toISOString(), jobsFetched: 441, jobsNew: 6, companiesFailed: 0 };

describe('Dashboard', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<Dashboard>;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [Dashboard], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Dashboard);
  });

  const answer = (part: string, body: object) => http.match((r) => r.urlWithParams.includes(part)).forEach((r) => r.flush(body));
  const fail = (part: string) => http.match((r) => r.urlWithParams.includes(part)).forEach((r) => r.flush({}, { status: 503, statusText: 'x' }));
  const text = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    return (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  };

  it('shows the numbers the services report', async () => {
    answer('/actuator/health', { status: 'UP' });
    answer('/profile', { fullName: 'Asha Rao' });
    answer('/jobs?newSinceDays=1', page([], 6));
    answer('/jobs?size=1', page([], 69));
    answer('/watchlist', [{ enabled: true, lastStatus: 'OK' }, { enabled: true, lastStatus: 'FAILED' }, { enabled: false, lastStatus: 'FAILED' }]);
    answer('/discovery/runs', page([run]));
    answer('/schedules', []);
    answer('minScore=75', page([], 8));
    answer('sort=score', page([{ id: 'a', jobId: 'j9', jobTitle: 'Java Developer', companyName: 'Stripe', score: 91, recommendation: 'STRONG_MATCH', completedAt: run.startedAt }]));
    answer('/ai/status', { pending: 1, done: 25, failed: 0 });
    answer('/ai/usage', { spentUsd: 2.47, budgetUsd: 10, calls: 312, exhausted: false });

    const t = await text();
    for (const part of [', Asha', 'found 6 new jobs', 'New jobs 6', 'Strong matches 8', 'Companies watched 2 1 could not be read', 'Read in the last run 441', 'Open jobs that fit 69', 'Analysed 25', '$2.47 of $10.00', 'Java Developer', 'Strong match']) expect(t).toContain(part);
    expect((fixture.nativeElement as HTMLElement).querySelector('a.match')?.getAttribute('href')).toBe('/recommendations?job=j9');
  });

  it('keeps working when the AI service is off: a dash and a reason, never a made-up zero', async () => {
    answer('/actuator/health', { status: 'UP' });
    answer('/jobs?newSinceDays=1', page([], 6));
    fail('/analyses');
    fail('/ai/');
    const t = await text();
    expect(t).toContain('New jobs 6');
    expect(t).toContain('Strong matches – could not be read');
    expect(t).toContain('Matches could not be read');
  });

  it('says so when nothing answers', async () => {
    fail('/actuator/health');
    expect(await text()).toContain('The services are not reachable.');
  });

  it('greets by the time of day', () => {
    expect([3, 9, 14, 21].map(greeting)).toEqual(['Good evening', 'Good morning', 'Good afternoon', 'Good evening']);
  });
});
