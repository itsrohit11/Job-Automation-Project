import { FormArray } from '@angular/forms';
import { FieldConfig } from './field-config';
import { applyDisabled, buildGroup, errorText, toPayload } from './record-form';

const fields: FieldConfig[] = [
  { kind: 'text', key: 'company', label: 'Company', required: true, maxLength: 10 },
  { kind: 'url', key: 'url', label: 'Link' },
  { kind: 'date', key: 'startDate', label: 'Start' },
  { kind: 'date', key: 'endDate', label: 'End', disabledWhen: (v) => v['current'] === true },
  { kind: 'checkbox', key: 'current', label: 'Current' },
  { kind: 'number', key: 'years', label: 'Years', min: 0, max: 60 },
  { kind: 'bullets', key: 'bullets', label: 'Achievements' },
];

describe('record form', () => {
  it('starts empty for a new record and filled for an existing one', () => {
    const empty = buildGroup(fields, null);
    expect(empty.get('company')?.value).toBe('');
    expect(empty.get('current')?.value).toBe(false);
    expect((empty.get('bullets') as FormArray).length).toBe(0);

    const filled = buildGroup(fields, { company: 'Acme', bullets: [{ id: 'b1', text: 'Built X' }] });
    expect(filled.get('company')?.value).toBe('Acme');
    expect((filled.get('bullets') as FormArray).length).toBe(1);
  });

  it('validates required, length and link fields', () => {
    const g = buildGroup(fields, null);
    expect(errorText(g.get('company'), fields[0])).toBe('Company is required');
    g.get('company')?.setValue('x'.repeat(11));
    expect(errorText(g.get('company'), fields[0])).toContain('At most 10');
    g.get('url')?.setValue('javascript:alert(1)');
    expect(g.get('url')?.valid).toBe(false);
    g.get('url')?.setValue('https://example.com/a');
    expect(g.get('url')?.valid).toBe(true);
    g.get('years')?.setValue(61);
    expect(g.get('years')?.valid).toBe(false);
  });

  it('disables and clears a field while disabledWhen is true, and re-enables it afterwards', () => {
    const g = buildGroup(fields, { endDate: '2024-01-01', current: false });
    g.get('current')?.setValue(true);
    applyDisabled(fields, g);
    expect(g.get('endDate')?.disabled).toBe(true);
    expect(g.get('endDate')?.value).toBe('');
    g.get('current')?.setValue(false);
    applyDisabled(fields, g);
    expect(g.get('endDate')?.enabled).toBe(true);
  });

  it('builds a clean payload: trims, empty → null, drops blank bullets, keeps bullet ids', () => {
    const g = buildGroup(fields, {
      company: '  Acme  ',
      url: '',
      years: 4.5,
      bullets: [{ id: 'b1', text: ' kept ' }, { id: 'b2', text: '   ' }, { id: null, text: 'new' }],
    });
    const payload = toPayload(fields, g.getRawValue(), { id: 'rec-1' });
    expect(payload['id']).toBe('rec-1');
    expect(payload['company']).toBe('Acme');
    expect(payload['url']).toBeNull();
    expect(payload['startDate']).toBeNull();
    expect(payload['years']).toBe(4.5);
    expect(payload['current']).toBe(false);
    expect(payload['bullets']).toEqual([{ id: 'b1', text: 'kept' }, { text: 'new' }]);
  });
});
