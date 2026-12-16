import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, getProperty, listChecklistTemplates, startSiteInspection } from '../../api';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { deviceId, deviceName } from './device';
import { SITE_INSPECTION_STORE, loadOntoDevice } from './site-inspections';
import { Notice } from '../../core/layout/notice';

export interface SiteInspectionStartData {
  readonly propertyId: number;
  /** The planned inspection of kind "Site inspection" this walk-through completes (decision 498). */
  readonly inspectionId?: number;
}

/**
 * "Start site inspection" (requirement 179): checklist and buildings; the walk-through is created on the server and
 * loaded onto this device. Closes with its ID.
 */
@Component({
  selector: 'ot-site-inspection-start-dialog',
  imports: [
    Notice,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title class="ot-title">
        {{ t('siteInspections.start.title') }}
        <ot-help-link chapter="site-inspection" anchor="start" />
      </h2>
      <mat-dialog-content>
        <mat-form-field class="full">
          <mat-label>{{ t('siteInspections.start.checklist') }}</mat-label>
          <mat-select
            [ngModel]="templateId()"
            (ngModelChange)="templateId.set($event)"
            data-testid="site-inspection-template"
          >
            @for (tpl of templates.value() ?? []; track tpl.id) {
              <mat-option
                [value]="tpl.id"
                [attr.data-testid]="'site-inspection-template-' + tpl.id"
              >
                {{ tpl.name }} ({{ t('siteInspections.points', { count: tpl.points }) }})
              </mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (buildings().length > 1) {
          <p class="label">{{ t('siteInspections.start.buildings') }}</p>
          @for (b of buildings(); track b.id) {
            <mat-checkbox
              [checked]="selected().includes(b.id)"
              (change)="toggle(b.id)"
              [attr.data-testid]="'site-inspection-building-' + b.id"
              >{{ b.name }}</mat-checkbox
            >
          }
        }
        <p class="hint">{{ t('siteInspections.start.hint') }}</p>
        @if (error()) {
          <ot-notice tone="error" role="alert" data-testid="site-inspection-start-error">{{
            error()
          }}</ot-notice>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="!templateId() || busy()"
          (click)="start()"
          data-testid="site-inspection-start"
        >
          {{ t('siteInspections.start.action') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .full {
      width: 100%;
    }
    mat-checkbox {
      display: block;
    }
    .label {
      margin: 0 0 var(--ot-space-1);
      font: var(--mat-sys-label-large);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class SiteInspectionStartDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<SiteInspectionStartDialog, number>);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly store = inject(SITE_INSPECTION_STORE);
  protected readonly data = inject<SiteInspectionStartData>(MAT_DIALOG_DATA);

  protected readonly templates = resource({
    loader: async () => {
      const all = await this.api.invoke(listChecklistTemplates, {});
      const language = this.transloco.getActiveLang();
      const preferred = all.find((t) => t.shipped && t.language === language) ?? all[0];
      if (preferred && this.templateId() === undefined) {
        this.templateId.set(preferred.id);
      }
      return all;
    },
  });
  private readonly property = resource({
    loader: () => this.api.invoke(getProperty, { id: this.data.propertyId }),
  });
  protected readonly buildings = computed(() =>
    this.property.hasValue() ? this.property.value().buildings : [],
  );
  protected readonly templateId = signal<number | undefined>(undefined);
  private readonly deselected = signal<number[]>([]);
  protected readonly selected = computed(() =>
    this.buildings()
      .map((b) => b.id)
      .filter((id) => !this.deselected().includes(id)),
  );
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected toggle(id: number): void {
    this.deselected.update((d) => (d.includes(id) ? d.filter((x) => x !== id) : [...d, id]));
  }

  protected async start(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const all = this.selected().length === this.buildings().length;
      const response = await this.api.invoke(startSiteInspection, {
        propertyId: this.data.propertyId,
        body: {
          templateId: this.templateId()!,
          buildingIds: all ? [] : this.selected(),
          inspectionId: this.data.inspectionId,
          deviceId: deviceId(),
          deviceName: deviceName(),
        },
      });
      await loadOntoDevice(this.api, this.store, response);
      this.ref.close(response.id);
    } catch (error) {
      if (problemOf(error)?.code === 'SITE_INSPECTION_RUNNING') {
        this.error.set(this.transloco.translate('siteInspections.start.running'));
      } else {
        this.feedback.failed(error, undefined, () => undefined);
      }
    } finally {
      this.busy.set(false);
    }
  }
}
