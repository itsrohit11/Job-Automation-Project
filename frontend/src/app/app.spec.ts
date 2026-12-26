import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { FEATURES, FEATURE_GROUPS } from './features/feature-registry';
import { Shell } from './layout/shell';

const shellRoute = routes.find((r) => r.component === Shell);
const shellChildren = shellRoute?.children ?? [];

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('the top navigation reaches every finished screen, and offers none that is not built yet', async () => {
    const fixture = TestBed.createComponent(Shell);
    await fixture.whenStable();
    const nav = (fixture.nativeElement as HTMLElement).querySelector('nav.app-nav') as HTMLElement;
    expect(nav.querySelectorAll('a.group-link').length).toBe(1);
    const triggers = Array.from(nav.querySelectorAll<HTMLButtonElement>('button.group-trigger'));
    expect(triggers.map((t) => t.textContent?.trim())).toEqual(['Find jobs', 'About you', 'Settings']);

    const reached = new Set<string>(['dashboard']);
    for (const trigger of triggers) {
      trigger.click();
      fixture.detectChanges();
      await fixture.whenStable();
      document.querySelectorAll<HTMLAnchorElement>('.nav-menu a.nav-item').forEach((a) => reached.add((a.getAttribute('href') ?? '').replace(/^\//, '')));
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      (document.querySelector('.cdk-overlay-backdrop') as HTMLElement | null)?.click();
      fixture.detectChanges();
      await fixture.whenStable();
    }
    // Job Details is opened from a list of jobs, never from a menu.
    const expected = FEATURES.filter((f) => f.implemented && f.path !== 'job-details').map((f) => f.path);
    expect([...reached].sort()).toEqual(expected.sort());
    expect(FEATURES.length).toBe(17);
  });

  it('every screen belongs to a known navigation section', () => {
    const ids = FEATURE_GROUPS.map((g) => g.id) as string[];
    for (const f of FEATURES) expect(ids).toContain(f.group);
  });
});

describe('routes', () => {
  it('everything except the login page sits behind the authentication guard', () => {
    expect(shellRoute?.canActivate?.length).toBe(1);
    const topLevel = routes.map((r) => r.path);
    expect(topLevel).toEqual(['login', '']);
  });

  it('a job can be opened by its id (job-details/:id) as well as without one', () => {
    expect(shellChildren.some((r) => r.path === 'job-details/:id')).toBe(true);
  });

  it('has a route for every feature', () => {
    for (const f of FEATURES) {
      expect(shellChildren.some((r) => r.path === f.path)).toBe(true);
    }
  });

  it('screens marked implemented have a real component, the others a placeholder', () => {
    for (const f of FEATURES) {
      const route = shellChildren.find((r) => r.path === f.path);
      expect(Boolean(route?.data) === !f.implemented).toBe(true); // only placeholders carry title/phase data
    }
  });
});

describe('feature registry', () => {
  it('has unique paths', () => {
    const paths = FEATURES.map((f) => f.path);
    expect(new Set(paths).size).toBe(paths.length);
  });

  it('marks the Phase 2 and Phase 3 screens as implemented', () => {
    for (const path of ['dashboard', 'profile', 'skills', 'preferences', 'job-discovery', 'job-details', 'watchlist', 'scheduler', 'integration-settings', 'system-logs']) {
      expect(FEATURES.find((f) => f.path === path)?.implemented).toBe(true);
    }
  });
});
