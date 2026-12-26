import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { COMMA, ENTER } from '@angular/cdk/keycodes';
import { MatChipInputEvent, MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';

/** Appends a value unless an equal one (ignoring case) is already there. Returns the same array when nothing changes. */
export function addUnique(values: readonly string[], raw: string, max: number): readonly string[] {
  const value = raw.trim();
  if (!value || values.length >= max || values.some((v) => v.toLowerCase() === value.toLowerCase())) return values;
  return [...values, value];
}

/** An editable list of short texts shown as chips: type, press Enter or comma to add, × to remove. */
@Component({
  selector: 'app-chip-list-field',
  imports: [MatChipsModule, MatFormFieldModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-form-field appearance="outline" subscriptSizing="dynamic">
      <mat-label>{{ label() }}</mat-label>
      <mat-chip-grid #grid [attr.aria-label]="label()">
        @for (v of values(); track v) {
          <mat-chip-row (removed)="remove(v)">
            {{ v }}
            <button matChipRemove type="button" [attr.aria-label]="'Remove ' + v">×</button>
          </mat-chip-row>
        }
        <input
          [placeholder]="placeholder()"
          [matChipInputFor]="grid"
          [matChipInputSeparatorKeyCodes]="separators"
          [matChipInputAddOnBlur]="true"
          (matChipInputTokenEnd)="add($event)"
        />
      </mat-chip-grid>
      @if (hint()) {
        <mat-hint>{{ hint() }}</mat-hint>
      }
    </mat-form-field>
  `,
  styles: `
    :host { display: block; margin-bottom: .9rem; }
    mat-form-field { width: 100%; }
    // The hint sits below the field; give it room so it never runs into the next field's label.
    mat-hint { white-space: normal; }
  `,
})
export class ChipListField {
  readonly label = input.required<string>();
  readonly hint = input('');
  readonly placeholder = input('Type and press Enter');
  readonly max = input(100);
  readonly values = model<readonly string[]>([]);

  protected readonly separators = [ENTER, COMMA] as const;

  protected add(event: MatChipInputEvent): void {
    this.values.set(addUnique(this.values(), event.value, this.max()));
    event.chipInput.clear();
  }

  protected remove(value: string): void {
    this.values.set(this.values().filter((v) => v !== value));
  }
}
