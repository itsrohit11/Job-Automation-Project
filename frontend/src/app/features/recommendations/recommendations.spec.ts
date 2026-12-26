import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MARKS_STORAGE_KEY } from '../../core/job-marks.service';
import { Recommendations } from './recommendations';

const at = new Date().toISOString();
const analysis = (n: number, score: number) => ({ id: `a${n}`, jobId: `j${n}`, jobTitle: `Job ${n}`, companyName: 'Stripe', status: 'DONE', score, recommendation: 'CONSIDER', createdAt: at, completedAt: at });
const job = (n: number, workMode: string) => ({ id: `j${n}`, title: `Job ${n}`, companyName: 'Stripe', location: 'Pune', workMode, applyUrl: 'https://example.com', firstSeenAt: at, lastSeenAt: at, status: 'ACTIVE', matchedSkills: [] });
const page = (items: unknown[], totalItems = items.length, no = 0) => ({ items, page: no, size: 100, totalItems, totalPages: Math.ceil(totalItems / 100) });

describe('Recommendations', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<Recommendations>;
  let el: HTMLElement;

  beforeEach(async () => {
    localStorage.removeItem(MARKS_STORAGE_KEY);
    TestBed.configureTestingModule({ imports: [Recommendations], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Recommendations);
    el = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });
  afterEach(() => fixture.destroy());

  const list = () => http.match((r) => r.url === '/api/v1/analyses');
  const settle = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  };
  const titles = () => Array.from(el.querySelectorAll('.item .title')).map((e) => e.textContent);
  const press = async (name: string) => {
    Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === name)!.click();
    await settle();
  };
  const start = async (total = 2) => {
    list().forEach((r) => r.flush(page([analysis(1, 91), analysis(2, 60)], total)));
    http.match((r) => r.url === '/api/v1/jobs').forEach((r) => r.flush(page([job(1, 'ONSITE'), job(2, 'REMOTE')])));
    await settle();
  };

  it('opens the best job next to the list, and the one from the address when there is one', async () => {
    await start();
    expect(titles()).toEqual(['Job 1', 'Job 2']);
    expect(http.match('/api/v1/jobs/j1').length).toBe(1);
    fixture.componentRef.setInput('job', 'j2');
    await settle();
    expect(http.match('/api/v1/jobs/j2').length).toBe(1);
    expect(el.querySelector('.item.selected .title')?.textContent).toBe('Job 2');
  });

  it('filters by work mode in the browser and by score in the service', async () => {
    await start();
    await press('Remote or hybrid');
    expect(titles()).toEqual(['Job 2']);
    await press('Remote or hybrid');
    await press('Score 55+');
    const asked = list();
    expect(asked.length).toBe(1);
    expect(asked[0].request.params.get('minScore')).toBe('55');
  });

  it('loads further pages behind the first one', async () => {
    await start(101);
    await press('Load more');
    const [next] = list();
    expect(next.request.params.get('page')).toBe('1');
    next.flush(page([analysis(3, 40)], 101, 1));
    await settle();
    expect(titles()).toEqual(['Job 1', 'Job 2', 'Job 3']);
  });

  it('shortlisting a job puts it on the shortlist', async () => {
    await start();
    await press('Shortlist');
    expect(el.textContent).toContain('No shortlisted jobs yet');
    await press('Shortlist');
    http.match('/api/v1/jobs/j1').filter((r) => !r.cancelled).forEach((r) => r.flush({ job: job(1, 'ONSITE'), description: '<b>plain</b>', companyId: null, closedAt: null, listings: [] }));
    await settle();
    expect(el.querySelector('.description')?.textContent).toBe('<b>plain</b>'); // text, never markup
    (el.querySelector('app-job-panel .mark') as HTMLButtonElement).click();
    await settle();
    await press('Shortlist');
    expect(titles()).toEqual(['Job 1']);
  });

  it('says so when the list cannot be loaded', async () => {
    list().forEach((r) => r.flush({}, { status: 503, statusText: 'x' }));
    await settle();
    expect(el.textContent).toContain('Could not load the recommendations.');
    expect(el.textContent).not.toContain('0 jobs');
  });
});
