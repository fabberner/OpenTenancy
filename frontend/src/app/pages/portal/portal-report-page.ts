import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import { Api, addPortalTicketPhoto, listPortalLeases, reportPortalDamage } from '../../api';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank, validationMessage } from '../../core/forms/validation-messages';
import { HelpLink } from '../../help/help-link';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

/** Photos per damage report and size per photo (requirement 027, decision 93). */
export const MAX_PHOTOS = 5;
export const MAX_PHOTO_BYTES = 10 * 1024 * 1024;
export const PHOTO_TYPES = 'image/jpeg,image/png,image/webp';

/** A place of a damage report: a unit of the lease or a building of its property (common area). */
interface Place {
  readonly key: string;
  readonly label: string;
  readonly common: boolean;
}

/**
 * Damage report from the portal (requirement 027): where (own unit or a common area), what, urgent or not, and up to
 * five photos. The ticket is created first, then the photos are uploaded one by one.
 */
@Component({
  selector: 'ot-portal-report-page',
  imports: [
    EmptyState,
    Notice,
    PageHeader,
    MatTooltipModule,
    HelpLink,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
    TranslocoPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      <ot-page-header [crumbs]="[{ label: t('nav.tickets'), link: '/portal/tickets' }]" />
      <div class="ot-title">
        <h1>{{ t('report.title') }}</h1>
        <ot-help-link chapter="portal-tenant" anchor="damage-reports" />
      </div>
      @if (leases.isLoading() || saving()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (leases.hasValue() && leases.value().length === 0) {
        <ot-empty-state [text]="t('home.noLease')" />
      } @else {
        <form data-unsaved class="form" [formGroup]="form" (ngSubmit)="submit()">
          @if (leaseOptions().length > 1) {
            <mat-form-field>
              <mat-label>{{ t('report.lease') }}</mat-label>
              <mat-select formControlName="leaseId" data-testid="portal-report-lease">
                @for (lease of leaseOptions(); track lease.id) {
                  <mat-option [value]="lease.id">{{ lease.label }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <div class="pair">
            <mat-form-field>
              <mat-label>{{ t('report.place') }}</mat-label>
              <mat-select formControlName="place" data-testid="portal-report-place">
                @for (option of places(); track option.key) {
                  <mat-option [value]="option.key">
                    {{
                      option.common
                        ? t('report.commonArea', { building: option.label })
                        : option.label
                    }}
                  </mat-option>
                }
              </mat-select>
              @if (message('place'); as m) {
                <mat-error>{{ m.key | transloco: m.params }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('report.what') }}</mat-label>
              <input
                matInput
                formControlName="title"
                maxlength="200"
                data-testid="portal-report-title"
              />
              @if (message('title'); as m) {
                <mat-error>{{ m.key | transloco: m.params }}</mat-error>
              }
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('report.description') }}</mat-label>
            <textarea
              matInput
              rows="4"
              formControlName="description"
              maxlength="4000"
              data-testid="portal-report-description"
            ></textarea>
            <mat-hint>{{ t('report.descriptionHint') }}</mat-hint>
          </mat-form-field>
          <mat-checkbox formControlName="urgent" data-testid="portal-report-urgent">
            {{ t('report.urgent') }}
          </mat-checkbox>
          <p class="hint">{{ t('report.urgentHint') }}</p>
          <!-- Requirement 184 (decision 529): consent to pass name and phone to the contractor. -->
          <mat-checkbox
            formControlName="contactConsent"
            data-testid="portal-report-contact-consent"
          >
            {{ t('report.contactConsent') }}
          </mat-checkbox>
          <p class="hint">{{ t('report.contactConsentHint') }}</p>

          <div class="photos">
            <h2>{{ t('report.photos') }}</h2>
            <p class="hint">{{ t('report.photosHint', { max: maxPhotos }) }}</p>
            <ul>
              @for (photo of photos(); track $index) {
                <li>
                  <mat-icon>image</mat-icon>
                  <span>{{ photo.name }}</span>
                  <button
                    matIconButton
                    type="button"
                    [attr.aria-label]="t('report.removePhoto')"
                    [matTooltip]="t('report.removePhoto')"
                    (click)="removePhoto($index)"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                </li>
              }
            </ul>
            @if (photoError(); as key) {
              <ot-notice tone="error" role="alert">{{ t('photoErrors.' + key) }}</ot-notice>
            }
            @if (photos().length < maxPhotos) {
              <input
                #fileInput
                type="file"
                hidden
                multiple
                [accept]="photoTypes"
                data-testid="portal-report-photos"
                (change)="addPhotos(fileInput)"
              />
              <button matButton="outlined" type="button" (click)="fileInput.click()">
                <mat-icon>add_a_photo</mat-icon>
                {{ t('report.addPhotos') }}
              </button>
            }
          </div>

          <div class="actions">
            <button
              matButton="filled"
              type="submit"
              data-testid="portal-report-submit"
              [disabled]="saving() || loading()"
            >
              {{ t('report.submit') }}
            </button>
          </div>
        </form>
      }
    </ng-container>
  `,
  styles: `
    @use 'breakpoints' as bp;
    .form {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      max-width: 56rem;
    }
    .pair {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      column-gap: var(--ot-space-4);
    }
    @include bp.content-from(43rem) {
      .pair {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin-top: 0;
    }
    .photos ul {
      list-style: none;
      padding: 0;
    }
    .photos li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .actions {
      margin-top: var(--ot-space-4);
    }
  `,
})
export class PortalReportPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);

  protected readonly maxPhotos = MAX_PHOTOS;
  protected readonly photoTypes = PHOTO_TYPES;
  protected readonly leases = resource({ loader: () => this.api.invoke(listPortalLeases) });
  /** Without the leases the place is missing, and the form could not be sent. */
  protected readonly loading = computed(() => this.leases.isLoading());
  protected readonly form = new FormGroup({
    leaseId: new FormControl<number | null>(null, Validators.required),
    place: new FormControl<string | null>(null, Validators.required),
    title: new FormControl('', { nonNullable: true, validators: [notBlank, Validators.required] }),
    description: new FormControl('', { nonNullable: true }),
    urgent: new FormControl(false, { nonNullable: true }),
    contactConsent: new FormControl(false, { nonNullable: true }),
  });
  protected readonly photos = signal<readonly File[]>([]);
  protected readonly photoError = signal<string | null>(null);
  protected readonly saving = signal(false);

  private readonly leaseId = toSignal(this.form.controls.leaseId.valueChanges, {
    initialValue: null,
  });

  /** Current leases first; the first is preselected. */
  protected readonly leaseOptions = computed(() =>
    this.leases.hasValue()
      ? this.leases
          .value()
          .filter((l) => l.status !== 'ENDED')
          .map((l) => ({
            id: l.id,
            label: `${l.propertyName} · ${l.units.map((u) => u.name).join(', ')}`,
          }))
      : [],
  );

  protected readonly places = computed<readonly Place[]>(() => {
    const id = this.leaseId() ?? this.leaseOptions()[0]?.id;
    const lease = this.leases.hasValue() ? this.leases.value().find((l) => l.id === id) : undefined;
    if (!lease) {
      return [];
    }
    return [
      ...lease.units.map((u) => ({ key: `unit:${u.unitId}`, label: u.name, common: false })),
      ...lease.buildings.map((b) => ({
        key: `building:${b.buildingId}`,
        label: b.name,
        common: true,
      })),
    ];
  });

  constructor() {
    // Another lease: its first unit is the place.
    this.form.controls.leaseId.valueChanges.pipe(takeUntilDestroyed()).subscribe((id) => {
      const lease = this.leases.hasValue()
        ? this.leases.value().find((l) => l.id === id)
        : undefined;
      this.form.controls.place.setValue(lease?.units[0] ? `unit:${lease.units[0].unitId}` : null);
    });
    // Preselect the first current lease and its first unit.
    effect(() => {
      const first = this.leases.hasValue()
        ? this.leases.value().find((l) => l.status !== 'ENDED')
        : undefined;
      if (first && this.form.controls.leaseId.value === null) {
        this.form.controls.leaseId.setValue(first.id);
      }
    });
  }

  protected message(name: 'place' | 'title') {
    const control = this.form.controls[name];
    return control.touched || control.dirty ? validationMessage(control.errors) : null;
  }

  protected addPhotos(input: HTMLInputElement): void {
    const files = Array.from(input.files ?? []);
    input.value = '';
    this.photoError.set(null);
    const accepted: File[] = [];
    for (const file of files) {
      if (!PHOTO_TYPES.split(',').includes(file.type)) {
        this.photoError.set('FileType');
      } else if (file.size > MAX_PHOTO_BYTES) {
        this.photoError.set('FileSize');
      } else {
        accepted.push(file);
      }
    }
    const all = [...this.photos(), ...accepted];
    if (all.length > MAX_PHOTOS) {
      this.photoError.set('tooMany');
    }
    this.photos.set(all.slice(0, MAX_PHOTOS));
  }

  protected removePhoto(index: number): void {
    this.photos.update((photos) => photos.filter((_, i) => i !== index));
  }

  protected async submit(): Promise<void> {
    if (this.form.controls.leaseId.value === null && this.leaseOptions().length > 0) {
      this.form.controls.leaseId.setValue(this.leaseOptions()[0].id);
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const [kind, placeId] = (v.place ?? '').split(':');
    this.saving.set(true);
    try {
      const created = await this.api.invoke(reportPortalDamage, {
        body: {
          leaseId: v.leaseId!,
          ...(kind === 'unit' ? { unitId: Number(placeId) } : { buildingId: Number(placeId) }),
          title: v.title.trim(),
          description: v.description.trim() || undefined,
          urgent: v.urgent,
          contactConsent: v.contactConsent,
        },
      });
      let failedPhotos = 0;
      for (const photo of this.photos()) {
        try {
          await this.api.invoke(addPortalTicketPhoto, {
            id: created.ticket.id,
            body: { file: photo },
          });
        } catch {
          failedPhotos++;
        }
      }
      // Sent: leaving the page needs no question (requirement 138).
      this.form.markAsPristine();
      await this.router.navigate(['/portal/tickets', created.ticket.id], {
        queryParams: failedPhotos > 0 ? { failedPhotos } : {},
      });
    } catch (error) {
      this.saving.set(false);
      if (problemOf(error)?.code === 'PORTAL_LIMIT') {
        this.photoError.set('reportLimit');
        return;
      }
      this.feedback.failed(error, this.form, () => this.leases.reload());
    }
  }
}
