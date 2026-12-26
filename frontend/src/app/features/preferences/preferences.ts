import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { PreferencesApi } from '../../core/api/profile-api';
import { mapHttpError } from '../../core/error-mapper';
import { Preferences, RolePreference, WORK_MODES } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { ChipListField } from '../../shared/chip-list-field';
import {
  EXCLUDED_LISTS,
  ListKey,
  WANTED_LISTS,
  addRole,
  groupRoles,
  setCategoryEnabled,
  validatePreferences,
} from './preferences-model';
import { PageIcon } from '../../shared/page-icon';

const WORK_MODE_LABELS: Record<string, string> = { REMOTE: 'Remote', HYBRID: 'Hybrid', ONSITE: 'On-site' };
const EMPTY_LISTS: Record<ListKey, readonly string[]> = {
  locations: [],
  requiredSkills: [],
  optionalSkills: [],
  companySizes: [],
  companyTypes: [],
  industries: [],
  employmentTypes: [],
  excludedCompanies: [],
  excludedTitles: [],
  excludedKeywords: [],
};


@Component({
  selector: 'app-job-preferences',
  imports: [
    FormsModule,
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    MatSlideToggleModule,
    ChipListField, PageIcon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './preferences.html',
  styleUrl: './preferences.scss',
})
export class JobPreferences {
  private readonly api = inject(PreferencesApi);
  private readonly notifications = inject(NotificationService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly wanted = WANTED_LISTS;
  protected readonly excluded = EXCLUDED_LISTS;
  protected readonly workModeOptions = WORK_MODES.map((m) => ({ value: m, label: WORK_MODE_LABELS[m] }));

  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly saving = signal(false);
  protected readonly errors = signal<readonly string[]>([]);

  protected readonly roles = signal<readonly RolePreference[]>([]);
  protected readonly workModes = signal<readonly string[]>([]);
  protected readonly lists = signal<Record<ListKey, readonly string[]>>({ ...EMPTY_LISTS });
  protected readonly groups = computed(() => groupRoles(this.roles()));
  protected readonly enabledRoleCount = computed(() => this.roles().filter((r) => r.enabled).length);

  protected readonly scalars = new FormGroup({
    minSalary: new FormControl<number | null>(null, [Validators.min(0)]),
    maxSalary: new FormControl<number | null>(null, [Validators.min(0)]),
    salaryCurrency: new FormControl<string>('INR', { nonNullable: true, validators: [Validators.required, Validators.pattern(/^[A-Za-z]{3}$/)] }),
    minExperienceYears: new FormControl<number | null>(null, [Validators.min(0), Validators.max(60)]),
    maxExperienceYears: new FormControl<number | null>(null, [Validators.min(0), Validators.max(60)]),
    postedWithinDays: new FormControl<number | null>(7, [Validators.min(1), Validators.max(90)]),
  });

  // new-role inputs
  protected newCategory = '';
  protected newTitle = '';

  private readonly version = signal(0);
  private readonly savedVersion = signal(0);
  protected readonly dirty = computed(() => this.version() !== this.savedVersion());

  constructor() {
    this.scalars.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.touch());
    this.api
      .get()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (p) => {
          this.apply(p);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  private touch(): void {
    this.version.update((v) => v + 1);
  }

  private apply(p: Preferences): void {
    this.scalars.reset(
      {
        minSalary: p.minSalary,
        maxSalary: p.maxSalary,
        salaryCurrency: p.salaryCurrency ?? 'INR',
        minExperienceYears: p.minExperienceYears,
        maxExperienceYears: p.maxExperienceYears,
        postedWithinDays: p.postedWithinDays,
      },
      { emitEvent: false },
    );
    this.roles.set(p.roles ?? []);
    this.workModes.set(p.workModes ?? []);
    this.lists.set({
      locations: p.locations ?? [],
      requiredSkills: p.requiredSkills ?? [],
      optionalSkills: p.optionalSkills ?? [],
      companySizes: p.companySizes ?? [],
      companyTypes: p.companyTypes ?? [],
      industries: p.industries ?? [],
      employmentTypes: p.employmentTypes ?? [],
      excludedCompanies: p.excludedCompanies ?? [],
      excludedTitles: p.excludedTitles ?? [],
      excludedKeywords: p.excludedKeywords ?? [],
    });
    this.savedVersion.set(this.version());
  }

  protected modeLabel(m: string): string {
    return WORK_MODE_LABELS[m] ?? m;
  }

  protected setList(key: ListKey, values: readonly string[]): void {
    this.lists.update((l) => ({ ...l, [key]: values }));
    this.touch();
  }

  protected setWorkModes(values: readonly string[]): void {
    this.workModes.set(values);
    this.touch();
  }

  protected toggleRole(role: RolePreference, enabled: boolean): void {
    this.roles.update((list) => list.map((r) => (r === role ? { ...r, enabled } : r)));
    this.touch();
  }

  protected toggleCategory(category: string, enabled: boolean): void {
    this.roles.update((list) => setCategoryEnabled(list, category, enabled));
    this.touch();
  }

  protected removeRole(role: RolePreference): void {
    this.roles.update((list) => list.filter((r) => r !== role));
    this.touch();
  }

  protected addNewRole(): void {
    const before = this.roles().length;
    this.roles.update((list) => addRole(list, this.newCategory, this.newTitle));
    if (this.roles().length > before) {
      this.newTitle = '';
      this.touch();
    }
  }

  protected save(): void {
    this.scalars.markAllAsTouched();
    const v = this.scalars.getRawValue();
    const body: Preferences = {
      minSalary: v.minSalary,
      maxSalary: v.maxSalary,
      salaryCurrency: v.salaryCurrency.trim().toUpperCase(),
      minExperienceYears: v.minExperienceYears,
      maxExperienceYears: v.maxExperienceYears,
      postedWithinDays: v.postedWithinDays,
      roles: [...this.roles()],
      workModes: [...this.workModes()],
      locations: [...this.lists().locations],
      requiredSkills: [...this.lists().requiredSkills],
      optionalSkills: [...this.lists().optionalSkills],
      companySizes: [...this.lists().companySizes],
      companyTypes: [...this.lists().companyTypes],
      industries: [...this.lists().industries],
      employmentTypes: [...this.lists().employmentTypes],
      excludedCompanies: [...this.lists().excludedCompanies],
      excludedTitles: [...this.lists().excludedTitles],
      excludedKeywords: [...this.lists().excludedKeywords],
    };
    const problems = this.scalars.invalid ? ['Please fix the highlighted fields.'] : validatePreferences(body);
    this.errors.set(problems);
    if (problems.length > 0) return;

    this.saving.set(true);
    const sentVersion = this.version();
    this.api.save(body).subscribe({
      next: (saved) => {
        this.saving.set(false);
        // keep edits made while the request was running; only mark clean when nothing changed meanwhile
        if (this.version() === sentVersion) this.apply(saved);
        this.notifications.show('success', 'Job preferences saved.', undefined, 4000);
      },
      error: (e: unknown) => {
        this.saving.set(false);
        const ui = e instanceof HttpErrorResponse ? mapHttpError(e) : null;
        if (ui && (ui.status === 400 || ui.status === 409)) this.errors.set(ui.details.length ? ui.details : [ui.message]);
      },
    });
  }
}
