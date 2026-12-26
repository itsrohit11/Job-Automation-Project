import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ProfileApi } from '../../core/api/profile-api';
import { PROFICIENCIES, SKILL_CATEGORIES, Skill } from '../../core/models';
import { CrudConfig, CrudSection } from '../../shared/crud-section';
import { PageIcon } from '../../shared/page-icon';

export const label = (value: string): string => value.charAt(0) + value.slice(1).toLowerCase().replace(/_/g, ' ');
export const SKILL_CATEGORY_LABELS: Record<string, string> = { AI_ML: 'AI / ML' };
const categoryLabel = (c: string): string => SKILL_CATEGORY_LABELS[c] ?? label(c);


@Component({
  selector: 'app-skills',
  imports: [CrudSection, PageIcon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1><app-page-icon feature="skills" />Technical Skills</h1>
    <p class="muted intro">Only skills you list here are used for matching jobs and tailoring resumes. Nothing is ever added for you.</p>
    <section class="card">
      <app-crud-section [config]="config" />
    </section>
  `,
  styles: `.intro { margin: 4px 0 20px; max-width: 720px; }`,
})
export class Skills {
  private readonly api = inject(ProfileApi);

  protected readonly config: CrudConfig<Skill> = {
    noun: 'skill',
    heading: 'Your skills',
    emptyText: 'No skills yet. Add the skills you want job matching and resumes to use.',
    api: this.api.skills,
    describe: (s) => s.name,
    fields: [
      { kind: 'text', key: 'name', label: 'Skill', required: true, maxLength: 100, full: true },
      { kind: 'select', key: 'category', label: 'Category', required: true, options: SKILL_CATEGORIES.map((c) => ({ value: c, label: categoryLabel(c) })) },
      { kind: 'select', key: 'proficiency', label: 'Proficiency', required: true, options: PROFICIENCIES.map((p) => ({ value: p, label: label(p) })) },
      { kind: 'number', key: 'yearsExperience', label: 'Years of experience', min: 0, max: 60, step: 0.5, hint: 'Optional' },
    ],
    columns: [
      { header: 'Skill', value: (s) => s.name },
      { header: 'Category', value: (s) => categoryLabel(s.category) },
      { header: 'Proficiency', value: (s) => label(s.proficiency) },
      { header: 'Years', value: (s) => (s.yearsExperience === null || s.yearsExperience === undefined ? '' : String(s.yearsExperience)) },
    ],
    defaults: { proficiency: 'INTERMEDIATE' },
  };
}
