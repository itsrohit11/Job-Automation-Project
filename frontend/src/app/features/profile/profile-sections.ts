import { Certification, Education, Employment, Project } from '../../core/models';
import { CrudConfig } from '../../shared/crud-section';
import { FieldConfig } from '../../shared/field-config';
import { SectionApi } from '../../core/api/section-api';

type Row = Record<string, unknown>;

const text = (v: string | null | undefined): string => v ?? '';
const period = (start: string | null | undefined, end: string | null | undefined, current = false): string =>
  [start, current ? 'present' : end].filter(Boolean).join(' – ');

/** Server-side rules mirrored here so the user sees them before saving. */
export function dateOrderProblem(start: unknown, end: unknown, what = 'end date'): string | null {
  return typeof start === 'string' && typeof end === 'string' && end < start ? `The ${what} must not be before the start date.` : null;
}

export function employmentRules(p: Row): string[] {
  const problems: string[] = [];
  if (p['current'] === true && p['endDate']) problems.push('A current job must not have an end date.');
  if (p['current'] !== true && !p['endDate']) problems.push('Enter an end date, or tick "I currently work here".');
  const order = dateOrderProblem(p['startDate'], p['endDate']);
  if (order) problems.push(order);
  return problems;
}

export const educationConfig = (api: SectionApi<Education>): CrudConfig<Education> => ({
  noun: 'education',
  heading: 'Education',
  emptyText: 'No education added yet.',
  api,
  describe: (e) => `${e.degree}, ${e.institution}`,
  fields: [
    { kind: 'text', key: 'institution', label: 'Institution', required: true, maxLength: 200 },
    { kind: 'text', key: 'degree', label: 'Degree', required: true, maxLength: 200 },
    { kind: 'text', key: 'fieldOfStudy', label: 'Field of study', maxLength: 200 },
    { kind: 'text', key: 'grade', label: 'Grade / CGPA', maxLength: 60 },
    { kind: 'date', key: 'startDate', label: 'Start date' },
    { kind: 'date', key: 'endDate', label: 'End date' },
    { kind: 'textarea', key: 'description', label: 'Notes', maxLength: 5000, rows: 3 },
  ] satisfies FieldConfig[],
  columns: [
    { header: 'Degree', value: (e) => e.degree },
    { header: 'Institution', value: (e) => e.institution },
    { header: 'Period', value: (e) => period(e.startDate, e.endDate) },
    { header: 'Grade', value: (e) => text(e.grade) },
  ],
  validate: (p) => [dateOrderProblem(p['startDate'], p['endDate'])].filter((m): m is string => m !== null),
});

export const employmentConfig = (api: SectionApi<Employment>): CrudConfig<Employment> => ({
  noun: 'job',
  heading: 'Employment',
  emptyText: 'No employment added yet. Each achievement you list is a verified fact that resumes may reuse.',
  api,
  describe: (e) => `${e.title} at ${e.company}`,
  fields: [
    { kind: 'text', key: 'company', label: 'Company', required: true, maxLength: 200 },
    { kind: 'text', key: 'title', label: 'Job title', required: true, maxLength: 200 },
    { kind: 'text', key: 'location', label: 'Location', maxLength: 200 },
    { kind: 'text', key: 'employmentType', label: 'Employment type', maxLength: 40, hint: 'e.g. Full-time, Contract' },
    { kind: 'date', key: 'startDate', label: 'Start date', required: true },
    { kind: 'date', key: 'endDate', label: 'End date', disabledWhen: (v) => v['current'] === true },
    { kind: 'checkbox', key: 'current', label: 'I currently work here' },
    { kind: 'textarea', key: 'summary', label: 'Role summary', maxLength: 5000, rows: 3 },
    { kind: 'text', key: 'technologies', label: 'Technologies used', maxLength: 500, full: true, hint: 'Comma-separated, e.g. Java, Spring Boot, MySQL' },
    { kind: 'bullets', key: 'bullets', label: 'Achievements', maxItems: 30, hint: 'One factual statement per line. Do not add anything you cannot stand behind in an interview.' },
  ] satisfies FieldConfig[],
  columns: [
    { header: 'Title', value: (e) => e.title },
    { header: 'Company', value: (e) => e.company },
    { header: 'Period', value: (e) => period(e.startDate, e.endDate, e.current) },
    { header: 'Achievements', value: (e) => String(e.bullets?.length ?? 0) },
  ],
  validate: employmentRules,
});

export const projectConfig = (api: SectionApi<Project>): CrudConfig<Project> => ({
  noun: 'project',
  heading: 'Projects',
  emptyText: 'No projects added yet.',
  api,
  describe: (p) => p.name,
  fields: [
    { kind: 'text', key: 'name', label: 'Project name', required: true, maxLength: 200 },
    { kind: 'text', key: 'role', label: 'Your role', maxLength: 200 },
    { kind: 'url', key: 'url', label: 'Link', maxLength: 300, hint: 'http:// or https:// only' },
    { kind: 'text', key: 'technologies', label: 'Technologies used', maxLength: 500 },
    { kind: 'date', key: 'startDate', label: 'Start date' },
    { kind: 'date', key: 'endDate', label: 'End date' },
    { kind: 'textarea', key: 'summary', label: 'Summary', maxLength: 5000, rows: 3 },
    { kind: 'bullets', key: 'bullets', label: 'Highlights', maxItems: 30 },
  ] satisfies FieldConfig[],
  columns: [
    { header: 'Project', value: (p) => p.name },
    { header: 'Role', value: (p) => text(p.role) },
    { header: 'Technologies', value: (p) => text(p.technologies) },
    { header: 'Highlights', value: (p) => String(p.bullets?.length ?? 0) },
  ],
  validate: (p) => [dateOrderProblem(p['startDate'], p['endDate'])].filter((m): m is string => m !== null),
});

export const certificationConfig = (api: SectionApi<Certification>): CrudConfig<Certification> => ({
  noun: 'certification',
  heading: 'Certifications',
  emptyText: 'No certifications added yet.',
  api,
  describe: (c) => c.name,
  fields: [
    { kind: 'text', key: 'name', label: 'Certification', required: true, maxLength: 200 },
    { kind: 'text', key: 'issuer', label: 'Issued by', maxLength: 200 },
    { kind: 'date', key: 'issueDate', label: 'Issued on' },
    { kind: 'date', key: 'expiryDate', label: 'Expires on' },
    { kind: 'text', key: 'credentialId', label: 'Credential ID', maxLength: 200 },
    { kind: 'url', key: 'credentialUrl', label: 'Credential link', maxLength: 300, hint: 'http:// or https:// only' },
  ] satisfies FieldConfig[],
  columns: [
    { header: 'Certification', value: (c) => c.name },
    { header: 'Issued by', value: (c) => text(c.issuer) },
    { header: 'Issued', value: (c) => text(c.issueDate) },
    { header: 'Expires', value: (c) => text(c.expiryDate) },
  ],
  validate: (p) => [dateOrderProblem(p['issueDate'], p['expiryDate'], 'expiry date')].filter((m): m is string => m !== null),
});
