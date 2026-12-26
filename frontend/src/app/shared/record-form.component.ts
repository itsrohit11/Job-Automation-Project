import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal } from '@angular/core';
import { FormArray, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { FieldConfig } from './field-config';
import { applyDisabled, bulletGroup, buildGroup, errorText, toPayload } from './record-form';

type Row = Record<string, unknown>;

/** A form generated from a list of field descriptions: used for profile sections, in dialogs and on a page. */
@Component({
  selector: 'app-record-form',
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatCheckboxModule, MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './record-form.component.html',
  styleUrl: './record-form.component.scss',
})
export class RecordForm {
  readonly fields = input.required<readonly FieldConfig[]>();
  /** Existing record to edit, or null for a new one. */
  readonly value = input<object | null>(null);
  /** Values merged into the payload as they are (e.g. the record id). */
  readonly extra = input<Row>({});
  /** Cross-field rules checked before saving; return a message per problem. */
  readonly validate = input<(payload: Row) => string[]>(() => []);
  readonly saving = input(false);
  /** Messages from the server for the last attempt. */
  readonly serverErrors = input<readonly string[]>([]);
  readonly submitLabel = input('Save');
  readonly showCancel = input(false);

  readonly saved = output<Row>();
  readonly cancelled = output<void>();

  protected readonly group = computed<FormGroup>(() => buildGroup(this.fields(), this.value() as Row | null));
  private readonly localErrors = signal<readonly string[]>([]);
  protected readonly errors = computed(() => [...this.localErrors(), ...this.serverErrors()]);

  constructor() {
    effect((onCleanup) => {
      const group = this.group();
      const fields = this.fields();
      const sub = group.valueChanges.subscribe(() => applyDisabled(fields, group));
      onCleanup(() => sub.unsubscribe());
    });
  }

  protected err(f: FieldConfig): string {
    return errorText(this.group().get(f.key), f);
  }

  protected bullets(key: string): FormArray {
    return this.group().get(key) as FormArray;
  }

  protected addBullet(key: string): void {
    this.bullets(key).push(bulletGroup());
  }

  protected removeBullet(key: string, index: number): void {
    this.bullets(key).removeAt(index);
  }

  protected moveBullet(key: string, index: number, delta: -1 | 1): void {
    const arr = this.bullets(key);
    const target = index + delta;
    if (target < 0 || target >= arr.length) return;
    const control = arr.at(index);
    arr.removeAt(index);
    arr.insert(target, control);
  }

  protected submit(): void {
    const group = this.group();
    group.markAllAsTouched();
    if (group.invalid) {
      this.localErrors.set(['Please fix the highlighted fields.']);
      return;
    }
    const payload = toPayload(this.fields(), group.getRawValue() as Row, this.extra());
    const problems = this.validate()(payload);
    this.localErrors.set(problems);
    if (problems.length === 0) this.saved.emit(payload);
  }
}
