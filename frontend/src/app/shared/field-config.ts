/** Declarative description of a form field; the generic record form and CRUD table are driven by these. */
interface FieldBase {
  readonly key: string;
  readonly label: string;
  readonly hint?: string;
  readonly required?: boolean;
  /** Layout: occupy the whole row of the two-column form grid. */
  readonly full?: boolean;
  /** Disable (and clear) the field while this returns true, e.g. end date of a current job. */
  readonly disabledWhen?: (value: Record<string, unknown>) => boolean;
}

export interface TextField extends FieldBase {
  readonly kind: 'text' | 'textarea' | 'url' | 'email';
  readonly maxLength?: number;
  readonly rows?: number;
}

export interface NumberField extends FieldBase {
  readonly kind: 'number';
  readonly min?: number;
  readonly max?: number;
  readonly step?: number;
}

export interface DateField extends FieldBase {
  readonly kind: 'date';
}

export interface CheckboxField extends FieldBase {
  readonly kind: 'checkbox';
}

export interface SelectField extends FieldBase {
  readonly kind: 'select';
  readonly options: readonly { value: string; label: string }[];
}

/** An ordered list of text lines (achievements). Every line keeps its server id across edits. */
export interface BulletsField extends FieldBase {
  readonly kind: 'bullets';
  readonly maxItems?: number;
}

export type FieldConfig = TextField | NumberField | DateField | CheckboxField | SelectField | BulletsField;

/** Matches the server rule (an empty value or an http(s) link); "javascript:" and friends are refused. */
export const HTTP_URL_PATTERN = /^https?:\/\/\S+$/;
