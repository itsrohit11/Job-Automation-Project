import { AbstractControl, FormArray, FormControl, FormGroup, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';
import { FieldConfig, HTTP_URL_PATTERN } from './field-config';

type Row = Record<string, unknown>;

const urlValidator: ValidatorFn = (c: AbstractControl): ValidationErrors | null => {
  const v = typeof c.value === 'string' ? c.value.trim() : '';
  return v === '' || HTTP_URL_PATTERN.test(v) ? null : { url: true };
};

function validatorsFor(field: FieldConfig): ValidatorFn[] {
  const list: ValidatorFn[] = [];
  if (field.required && field.kind !== 'checkbox') list.push(Validators.required);
  if (field.kind === 'text' || field.kind === 'textarea' || field.kind === 'url' || field.kind === 'email') {
    if (field.maxLength) list.push(Validators.maxLength(field.maxLength));
    if (field.kind === 'url') list.push(urlValidator);
    if (field.kind === 'email') list.push(Validators.email);
  }
  if (field.kind === 'number') {
    if (field.min !== undefined) list.push(Validators.min(field.min));
    if (field.max !== undefined) list.push(Validators.max(field.max));
  }
  return list;
}

export function bulletGroup(bullet?: { id?: string | null; text?: string | null }): FormGroup {
  return new FormGroup({
    id: new FormControl<string | null>(bullet?.id ?? null),
    text: new FormControl<string>(bullet?.text ?? '', { nonNullable: true, validators: [Validators.required, Validators.maxLength(1000)] }),
  });
}

/** Builds the reactive form for the fields, filled from an existing record (or empty). */
export function buildGroup(fields: readonly FieldConfig[], value: Row | null): FormGroup {
  const group = new FormGroup<Record<string, AbstractControl>>({});
  for (const f of fields) {
    const current = value?.[f.key];
    if (f.kind === 'bullets') {
      const bullets = Array.isArray(current) ? (current as { id?: string; text?: string }[]) : [];
      group.addControl(f.key, new FormArray(bullets.map((b) => bulletGroup(b))));
    } else if (f.kind === 'checkbox') {
      group.addControl(f.key, new FormControl<boolean>(current === true, { nonNullable: true }));
    } else {
      group.addControl(f.key, new FormControl(current ?? (f.kind === 'select' ? null : f.kind === 'number' ? null : ''), validatorsFor(f)));
    }
  }
  applyDisabled(fields, group);
  return group;
}

/** Enables or disables fields according to `disabledWhen`; a disabled field is cleared. */
export function applyDisabled(fields: readonly FieldConfig[], group: FormGroup): void {
  const raw = group.getRawValue() as Row;
  for (const f of fields) {
    if (!f.disabledWhen) continue;
    const control = group.get(f.key);
    if (!control) continue;
    const shouldDisable = f.disabledWhen(raw);
    if (shouldDisable && control.enabled) {
      control.setValue(f.kind === 'checkbox' ? false : f.kind === 'number' ? null : '', { emitEvent: false });
      control.disable({ emitEvent: false });
    } else if (!shouldDisable && control.disabled) {
      control.enable({ emitEvent: false });
    }
  }
}

/**
 * Converts the form into the JSON the API expects: text is trimmed and empty text becomes null,
 * empty bullet lines are dropped, bullet ids are kept so the server can keep matching them.
 */
export function toPayload(fields: readonly FieldConfig[], raw: Row, extra: Row = {}): Row {
  const out: Row = { ...extra };
  for (const f of fields) {
    const v = raw[f.key];
    if (f.kind === 'bullets') {
      const lines = Array.isArray(v) ? (v as { id?: string | null; text?: string }[]) : [];
      out[f.key] = lines
        .map((b) => ({ id: b.id ?? null, text: (b.text ?? '').trim() }))
        .filter((b) => b.text !== '')
        .map((b) => (b.id ? b : { text: b.text }));
    } else if (f.kind === 'checkbox') {
      out[f.key] = v === true;
    } else if (f.kind === 'number') {
      out[f.key] = typeof v === 'number' && Number.isFinite(v) ? v : null;
    } else if (typeof v === 'string') {
      const t = v.trim();
      out[f.key] = t === '' ? null : t;
    } else {
      out[f.key] = v ?? null;
    }
  }
  return out;
}

/** Human-readable text for the first problem of a control, or '' when it is valid. */
export function errorText(control: AbstractControl | null, field: FieldConfig): string {
  const e = control?.errors;
  if (!e) return '';
  if (e['required']) return `${field.label} is required`;
  if (e['maxlength']) return `At most ${(e['maxlength'] as { requiredLength: number }).requiredLength} characters`;
  if (e['email']) return 'Enter a valid email address';
  if (e['url']) return 'Enter a link starting with http:// or https://';
  if (e['min']) return `Must be at least ${(e['min'] as { min: number }).min}`;
  if (e['max']) return `Must be at most ${(e['max'] as { max: number }).max}`;
  return 'Invalid value';
}
