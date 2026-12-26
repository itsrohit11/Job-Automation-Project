import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatMenuModule } from '@angular/material/menu';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AuthService } from '../core/auth/auth.service';
import { ThemeMode, ThemeService } from '../core/theme.service';
import { FEATURES, FEATURE_GROUPS, FeatureEntry, FeatureGroup, NAV_FEATURES } from '../features/feature-registry';
import { Icon } from '../shared/icon';
import { IconName } from '../shared/icons';

/**
 * App frame: a top bar with one menu per section, and a row of tabs for the section you are in.
 * The Dashboard (the only "Overview" screen) is a direct link; every other finished screen is in its section's menu.
 */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatMenuModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell {
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);
  protected readonly theme = inject(ThemeService);
  protected readonly themeOptions: { mode: ThemeMode; label: string; icon: IconName }[] = [
    { mode: 'light', label: 'Light', icon: 'light_mode' },
    { mode: 'dark', label: 'Dark', icon: 'dark_mode' },
    { mode: 'system', label: 'Same as system', icon: 'brightness_auto' },
  ];
  protected readonly themeIcon = computed<IconName>(() => this.themeOptions.find((o) => o.mode === this.theme.mode())?.icon ?? 'brightness_auto');
  protected readonly themeLabel = computed(() => this.themeOptions.find((o) => o.mode === this.theme.mode())?.label ?? '');

  protected readonly byGroup = Object.fromEntries(FEATURE_GROUPS.map((g) => [g.id, NAV_FEATURES.filter((f) => f.group === g.id)])) as Record<FeatureGroup, FeatureEntry[]>;
  /** Sections that open a menu: not Overview (just the Dashboard, a plain link), and not a section without a finished screen. */
  protected readonly menuGroups = FEATURE_GROUPS.filter((g) => g.id !== 'overview' && this.byGroup[g.id].length > 0);

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );

  /** Section of the screen on display, from the first part of the address (job-details/123 → job-details). */
  protected readonly currentGroup = computed<FeatureGroup | null>(() => {
    const first = this.url().split(/[/?#]/).filter(Boolean)[0] ?? '';
    return FEATURES.find((f) => f.path === first)?.group ?? null;
  });
  protected readonly currentTabs = computed(() => {
    const g = this.currentGroup();
    return g ? this.byGroup[g] : [];
  });
  protected readonly initial = computed(() => (this.auth.user()?.username ?? '?').charAt(0));

  protected itemsOf(group: { id: FeatureGroup }): FeatureEntry[] {
    return this.byGroup[group.id];
  }

  protected signOut(): void {
    this.auth.logout().subscribe();
  }
}
