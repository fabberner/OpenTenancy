import { toSignal } from '@angular/core/rxjs-interop';
import { firstValueFrom, startWith } from 'rxjs';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  OnInit,
  resource,
  signal,
  viewChild,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  addPortalRequestAttachment,
  createPortalRequest,
  listPortalDispatches,
  listPortalLeases,
  listPortalProperties,
  listPortalRequestTypes,
} from '../../api';
import { formatInstantDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank, validationMessage } from '../../core/forms/validation-messages';
import { HelpLink } from '../../help/help-link';
import { SessionService } from '../../core/auth/session.service';
import { RequestType } from '../requests/requests';
import { PortalRequestForm } from './portal-request-form';
import { Notice } from '../../core/layout/notice';

const MAX_ATTACHMENTS = 5;
const MAX_BYTES = 20 * 1024 * 1024;
const ACCEPT = 'application/pdf,image/jpeg,image/png,image/webp';
/** "Send a request" of a dispatch names one of the newest dispatches (requirement 092, decision 629). */
const DISPATCHES_SEARCHED = 100;

/** What a request is about: a lease (tenants) or a property or unit (owners). */
interface Subject {
  readonly key: string;
  readonly label: string;
  readonly leaseId?: number;
  readonly propertyId?: number;
  readonly unitId?: number;
}

/**
 * A new request (requirement 059): the type, what it is about, the type's form and up to five attachments. The
 * request is created first, then the attachments are uploaded one by one.
 */
@Component({
  selector: 'ot-portal-request-new-page',
  imports: [
    Notice,
    PageHeader,
    MatTooltipModule,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatRadioModule,
    MatSelectModule,
    ReactiveFormsModule,
    PortalRequestForm,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header [crumbs]="[{ label: t('portal.nav.requests'), link: '/portal/requests' }]" />
      <div class="ot-title">
        <h1>{{ t('portal.requests.new') }}</h1>
        @if (helpChapter() === 'portal-owner') {
          <ot-help-link chapter="portal-owner" anchor="requests" />
        } @else {
          <ot-help-link chapter="portal-tenant" anchor="requests" />
        }
      </div>
      @if (types.isLoading() || saving()) {
        <mat-progress-bar mode="indeterminate" />
      }
      <form data-unsaved class="form" [formGroup]="form" (ngSubmit)="submit()">
        <mat-radio-group formControlName="type" class="types" data-testid="portal-request-type">
          @for (type of typeList(); track type) {
            <mat-radio-button [value]="type" [attr.data-testid]="'portal-request-type-' + type">
              {{ t('requests.types.' + type) }}
              <div class="hint">{{ t('portal.requests.typeHints.' + type) }}</div>
            </mat-radio-button>
          }
        </mat-radio-group>

        @if (subjects().length > 1) {
          <mat-form-field>
            <mat-label>{{ t('portal.requests.about') }}</mat-label>
            <mat-select formControlName="subject" data-testid="portal-request-subject">
              @for (s of subjects(); track s.key) {
                <mat-option [value]="s.key">{{ s.label }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        }

        @if (form.controls.type.value === 'METER_READING') {
          <p>
            <a routerLink="/portal/meter-readings" data-testid="request-meter-link">{{
              t('portal.requests.meterLink')
            }}</a>
          </p>
        } @else if (form.controls.type.value && form.controls.type.value !== 'OTHER') {
          <ot-portal-request-form
            #typeForm
            [type]="form.controls.type.value"
            [leaseId]="subjectLeaseId()"
            [owner]="subjectIsOwnership()"
          />
        }
        @if (form.controls.type.value === 'OTHER') {
          <mat-form-field>
            <mat-label>{{ t('portal.requests.text') }}</mat-label>
            <textarea
              matInput
              rows="5"
              maxlength="4000"
              formControlName="text"
              data-testid="portal-request-text"
            ></textarea>
            @if (message(); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
        }

        <div class="attachments">
          <h2>{{ t('portal.requests.attachments') }}</h2>
          <p class="hint">{{ t('portal.requests.attachmentsHint', { max: maxAttachments }) }}</p>
          <ul>
            @for (file of files(); track $index) {
              <li>
                <mat-icon>attach_file</mat-icon>
                <span>{{ file.name }}</span>
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('portal.requests.removeAttachment')"
                  [matTooltip]="t('portal.requests.removeAttachment')"
                  (click)="remove($index)"
                >
                  <mat-icon>close</mat-icon>
                </button>
              </li>
            }
          </ul>
          @if (fileError(); as error) {
            <ot-notice tone="error" role="alert">{{
              t('portal.requests.fileErrors.' + error)
            }}</ot-notice>
          }
          @if (files().length < maxAttachments) {
            <input
              #fileInput
              type="file"
              hidden
              multiple
              [accept]="accept"
              data-testid="portal-request-files"
              (change)="add(fileInput)"
            />
            <button matButton="outlined" type="button" (click)="fileInput.click()">
              <mat-icon>attach_file</mat-icon>
              {{ t('portal.requests.addAttachments') }}
            </button>
          }
        </div>

        <div class="actions">
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving() || !form.controls.type.value"
            data-testid="portal-request-submit"
          >
            {{ t('portal.requests.send') }}
          </button>
        </div>
      </form>
    </ng-container>
  `,
  styles: `
    .form {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
      max-width: 640px;
    }
    .types {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
      margin: var(--ot-space-2) 0 var(--ot-space-4);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .attachments ul {
      list-style: none;
      padding: 0;
    }
    .attachments li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
  `,
})
export class PortalRequestNewPage implements OnInit {
  private readonly api = inject(Api);
  private readonly session = inject(SessionService);
  /** Owners without lease read the owner chapter of the portal help. */
  protected readonly helpChapter = computed(() =>
    this.session.portalRole() === 'OWNER' ? 'portal-owner' : 'portal-tenant',
  );
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  /** From "Send a request" of a dispatch: the type and the dispatch it is about, read once. */
  private readonly linked = inject(ActivatedRoute).snapshot.queryParamMap;

  protected readonly types = resource({ loader: () => this.api.invoke(listPortalRequestTypes) });
  private readonly leases = resource({ loader: () => this.api.invoke(listPortalLeases) });
  private readonly ownerships = resource({ loader: () => this.api.invoke(listPortalProperties) });
  protected readonly saving = signal(false);
  protected readonly files = signal<File[]>([]);
  protected readonly fileError = signal<string | null>(null);
  protected readonly maxAttachments = MAX_ATTACHMENTS;
  protected readonly accept = ACCEPT;

  protected readonly form = new FormGroup({
    type: new FormControl<RequestType | null>(null, Validators.required),
    subject: new FormControl<string | null>(null),
    text: new FormControl('', {
      nonNullable: true,
      validators: [notBlank, Validators.maxLength(4000)],
    }),
  });

  protected readonly typeList = computed(() => (this.types.hasValue() ? this.types.value() : []));
  private readonly typeForm = viewChild<PortalRequestForm>('typeForm');
  private readonly subjectKey = toSignal(
    this.form.controls.subject.valueChanges.pipe(startWith(this.form.controls.subject.value)),
  );
  protected readonly subjectLeaseId = computed(
    () => this.subjects().find((s) => s.key === this.subjectKey())?.leaseId,
  );
  protected readonly subjectIsOwnership = computed(() => {
    const subject = this.subjects().find((s) => s.key === this.subjectKey());
    return !!subject && subject.leaseId === undefined;
  });
  /** Current leases first, then the owned properties and units. */
  protected readonly subjects = computed<Subject[]>(() => {
    const leases = this.leases.hasValue() ? this.leases.value() : [];
    const ownerships = this.ownerships.hasValue() ? this.ownerships.value() : [];
    return [
      ...[...leases]
        .sort((a, b) => Number(a.status === 'ENDED') - Number(b.status === 'ENDED'))
        .map((l) => ({
          key: `lease:${l.id}`,
          label: `${l.propertyName} · ${l.units.map((u) => u.name).join(', ')}`,
          leaseId: l.id,
        })),
      ...ownerships
        .filter((o) => !o.validTo)
        .map((o) => ({
          key: o.unitId ? `unit:${o.unitId}` : `property:${o.propertyId}`,
          label: o.unitName ? `${o.propertyName} · ${o.unitName}` : o.propertyName,
          ...(o.unitId ? { unitId: o.unitId } : { propertyId: o.propertyId }),
        })),
    ];
  });

  constructor() {
    // The type of the link if the user may send it, otherwise the only type is preselected; the first subject too.
    const linkedType = this.linked.get('type');
    effect(() => {
      const types = this.typeList();
      if (!this.form.controls.type.value) {
        const requested = types.find((type) => type === linkedType);
        if (requested) {
          this.form.controls.type.setValue(requested);
        } else if (types.length === 1) {
          this.form.controls.type.setValue(types[0]);
        }
      }
      const subjects = this.subjects();
      if (subjects.length > 0 && !this.form.controls.subject.value) {
        this.form.controls.subject.setValue(subjects[0].key);
      }
    });
  }

  ngOnInit(): void {
    void this.prefillAbout();
  }

  /** Prefills the text with the dispatch the request is about; an unknown dispatch is ignored (decision 629). */
  private async prefillAbout(): Promise<void> {
    const about = Number(this.linked.get('about'));
    if (!Number.isInteger(about) || about <= 0) {
      return;
    }
    try {
      const dispatches = await this.api.invoke(listPortalDispatches, {
        page: 0,
        size: DISPATCHES_SEARCHED,
      });
      const dispatch = dispatches.items.find((d) => d.id === about);
      if (!dispatch || this.form.controls.text.value) {
        return;
      }
      const text = await firstValueFrom(
        this.transloco.selectTranslate('portal.requests.regarding', {
          subject: dispatch.subject,
          date: formatInstantDate(dispatch.sentAt, this.transloco.getActiveLang()),
        }),
      );
      this.form.controls.text.setValue(text);
    } catch {
      // Without the dispatch the request is written without the prefilled text.
    }
  }

  protected message() {
    const control = this.form.controls.text;
    return control.touched || control.dirty ? validationMessage(control.errors) : null;
  }

  protected add(input: HTMLInputElement): void {
    const chosen = Array.from(input.files ?? []);
    input.value = '';
    this.fileError.set(null);
    const accepted = chosen.filter((file) => {
      if (!ACCEPT.split(',').includes(file.type)) {
        this.fileError.set('FileType');
        return false;
      }
      if (file.size > MAX_BYTES) {
        this.fileError.set('FileSize');
        return false;
      }
      return true;
    });
    const all = [...this.files(), ...accepted];
    if (all.length > MAX_ATTACHMENTS) {
      this.fileError.set('tooMany');
    }
    this.files.set(all.slice(0, MAX_ATTACHMENTS));
  }

  protected remove(index: number): void {
    this.files.update((files) => files.filter((_, i) => i !== index));
  }

  protected async submit(): Promise<void> {
    const type = this.form.controls.type.value;
    if (!type) {
      return;
    }
    if (type === 'METER_READING') {
      return;
    }
    if (type === 'OTHER' && this.form.controls.text.invalid) {
      this.form.controls.text.markAsTouched();
      return;
    }
    const typed = type === 'OTHER' ? null : (this.typeForm()?.payload() ?? null);
    if (type !== 'OTHER' && typed === null) {
      return;
    }
    const subject = this.subjects().find((s) => s.key === this.form.controls.subject.value);
    this.saving.set(true);
    try {
      const created = await this.api.invoke(createPortalRequest, {
        body: {
          type,
          ...(subject?.leaseId ? { leaseId: subject.leaseId } : {}),
          ...(subject?.propertyId ? { propertyId: subject.propertyId } : {}),
          ...(subject?.unitId ? { unitId: subject.unitId } : {}),
          payload: typed ?? { text: this.form.controls.text.value.trim() },
        },
      });
      let failed = 0;
      for (const file of this.files()) {
        try {
          await this.api.invoke(addPortalRequestAttachment, { id: created.id, body: { file } });
        } catch {
          failed++;
        }
      }
      // Sent: leaving the page needs no question (requirement 138).
      this.form.markAsPristine();
      await this.router.navigate(['/portal/requests', created.id], {
        queryParams: failed > 0 ? { failedAttachments: failed } : {},
      });
    } catch (error) {
      this.saving.set(false);
      this.feedback.failed(error, this.form, () => this.types.reload());
    }
  }
}
