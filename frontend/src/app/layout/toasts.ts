import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { NotificationService } from '../core/notification.service';
import { Icon } from '../shared/icon';
import { IconName } from '../shared/icons';

const KIND_ICONS: Record<string, IconName> = { error: 'error', warning: 'warning', success: 'check_circle', info: 'info' };

@Component({
  selector: 'app-toasts',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="toasts" aria-live="polite">
      @for (t of notifications.toasts(); track t.id) {
        <div class="toast" [class]="t.kind" role="status">
          <app-icon class="kind" [name]="icon(t.kind)" [size]="20" />
          <div class="body">
            <span>{{ t.message }}</span>
            @if (t.correlationId) {
              <small>Reference: {{ t.correlationId }}</small>
            }
          </div>
          <button type="button" class="close" aria-label="Dismiss" (click)="notifications.dismiss(t.id)"><app-icon name="close" [size]="16" /></button>
        </div>
      }
    </div>
  `,
  styles: `
    .toasts { position: fixed; right: 1.25rem; bottom: 1.25rem; display: flex; flex-direction: column; gap: .6rem; max-width: 400px; z-index: 2000; }
    .toast {
      display: flex; align-items: flex-start; gap: .65rem;
      background: var(--surface); border: 1px solid var(--border); border-radius: 12px;
      padding: .7rem .6rem .7rem .8rem; box-shadow: var(--shadow-lg);
      animation: enter .18s ease-out;
      .kind { margin-top: .05rem; }
      &.error .kind { color: var(--danger); }
      &.warning .kind { color: var(--warn); }
      &.success .kind { color: var(--good); }
      &.info .kind { color: var(--info); }
      .body { flex: 1; display: flex; flex-direction: column; gap: .15rem; font-size: .9rem; }
      small { color: var(--text-muted); word-break: break-all; }
    }
    .close { border: 0; background: transparent; color: var(--text-faint); cursor: pointer; padding: .15rem; border-radius: 6px; line-height: 0; &:hover { background: var(--neutral-bg); color: var(--text); } }
    @keyframes enter { from { opacity: 0; transform: translateY(6px); } }
    @media (prefers-reduced-motion: reduce) { .toast { animation: none; } }
  `,
})
export class Toasts {
  protected readonly notifications = inject(NotificationService);
  protected icon(kind: string): IconName {
    return KIND_ICONS[kind] ?? 'info';
  }
}
