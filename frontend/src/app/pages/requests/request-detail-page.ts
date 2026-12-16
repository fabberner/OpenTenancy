import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
  viewChild,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { MessageThread } from '../../core/conversation/message-thread';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  AttachmentResponse,
  RequestResponse,
  decideRequest,
  downloadRequestAttachment,
  getRequest,
  reviewRequest,
  writeRequestMessage,
  FollowUpRequest,
  getLease,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { MeterReadingReview } from './meter-reading-review';
import { RequestDetails } from './request-details';
import { RequestReviewFacts } from './request-review-facts';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDecimal } from '../../core/format';
import { FollowUpDialog, FollowUpDialogData } from './follow-up-dialog';
import { displayStatus, isOpen, requestText } from './requests';
import { dialogSize } from '../../core/dialog/dialog-size';
import { placeOf } from '../calendar/object-appointments';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

/**
 * One request from the portal (requirement 059): requester and object, the data of the type, attachments, messages
 * with internal notes, questions to the requester and the decision. Opening it as a decider puts a submitted request
 * in review (decision 169).
 */
@Component({
  selector: 'ot-request-detail-page',
  imports: [
    EmptyState,
    Notice,
    Status,
    MessageThread,
    PageHeader,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MeterReadingReview,
    RequestDetails,
    RequestReviewFacts,
    ReactiveFormsModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './request-detail-page.html',
  styleUrls: ['../properties/property-detail-page.scss', './request-detail-page.scss'],
})
export class RequestDetailPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly badge = inject(TaskBadgeService);
  private readonly dialog = inject(MatDialog);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly transloco = inject(TranslocoService);
  protected readonly displayStatus = displayStatus;
  /** Open follow-up tasks of the request: "in progress" while there are any (requirement 151). */
  protected readonly openTasks = computed(() =>
    this.request.hasValue() ? this.request.value().followUps.filter((f) => !f.done).length : 0,
  );

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  protected readonly request = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getRequest, params),
  });
  protected readonly busy = signal(false);
  protected readonly message = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(4000)],
  });
  protected readonly internal = new FormControl(false, { nonNullable: true });
  protected readonly question = new FormControl(false, { nonNullable: true });
  protected readonly answer = new FormControl('', {
    nonNullable: true,
    validators: Validators.maxLength(4000),
  });
  protected readonly answerMissing = signal(false);

  protected readonly open = computed(
    () => this.request.hasValue() && isOpen(this.request.value().status),
  );
  /**
   * "Offer appointments" (requirement 216, decision 486): slots for the tenants of the lease while the request is open;
   * owner requests have no lease and get none.
   */
  protected readonly canOffer = computed(
    () => this.currentUser.canEditTasks() && this.open() && !!this.request.value()?.leaseId,
  );
  /** Deciders write and decide; legal declarations need the extra permission (decision 171). */
  protected readonly canWrite = computed(() => this.currentUser.canDecideRequests() && this.open());
  protected readonly canDecide = computed(
    () =>
      this.canWrite() &&
      this.request.hasValue() &&
      (!this.request.value().legalDeclaration || this.currentUser.canDecideLegalRequests()),
  );
  protected readonly requestText = requestText;
  /** The facts for deciding (requirement 220): for the types of requirement 061 while the request is open. */
  protected readonly reviewFacts = computed(
    () =>
      this.open() &&
      ['CONTACT_CHANGE', 'CO_RESIDENT', 'SUBLEASE', 'LANDLORD_CONFIRMATION'].includes(
        this.request.value()!.type,
      ),
  );
  /** The lease of an approved sublease, for "Add subletting surcharge" (requirement 220, L31). */
  private readonly surchargeLease = resource({
    params: () => {
      const r = this.request.hasValue() ? this.request.value() : undefined;
      return r?.type === 'SUBLEASE' &&
        r.status === 'APPROVED' &&
        r.resultType === 'PERMISSION' &&
        r.leaseId &&
        this.currentUser.canEditMasterData()
        ? { id: r.leaseId }
        : undefined;
    },
    loader: ({ params }) => this.api.invoke(getLease, params),
  });
  protected readonly canAddSurcharge = computed(
    () => this.surchargeLease.hasValue() && !this.surchargeLease.value()!.propertyArchived,
  );
  /** The review of reported meter readings, for the decision per meter (requirement 060). */
  protected readonly readingsReview = viewChild<MeterReadingReview>('readings');
  protected readonly details = viewChild<RequestDetails>('details');
  protected readonly formatDateTime = formatDateTime;
  protected readonly formatDate = formatDate;

  /** Time slots the tenants of the lease choose from in the portal, linked to the request. */
  protected async offerAppointments(request: RequestResponse): Promise<void> {
    if (!request.leaseId) {
      return;
    }
    const [{ OfferDialog }, place] = await Promise.all([
      import('../calendar/offer-dialog'),
      placeOf(this.api, request.propertyId),
    ]);
    this.dialog.open(OfferDialog, {
      ...dialogSize('m'),
      data: {
        leaseId: request.leaseId,
        portalRequestId: request.id,
        propertyId: request.propertyId,
        title: this.transloco.translate('requests.types.' + request.type),
        place,
      },
    });
  }

  constructor() {
    // A decider opening a submitted request puts it in review.
    effect(() => {
      const request = this.request.hasValue() ? this.request.value() : null;
      if (request?.status === 'SUBMITTED' && this.currentUser.canDecideRequests()) {
        void this.api
          .invoke(reviewRequest, { id: request.id })
          .then((reviewed) => this.request.set(reviewed))
          .catch(() => undefined);
      }
    });
  }

  protected async send(request: RequestResponse): Promise<void> {
    if (this.message.invalid || !this.message.value.trim()) {
      this.message.markAsTouched();
      return;
    }
    const internal = this.internal.value;
    await this.run(async () => {
      const saved = await this.api.invoke(writeRequestMessage, {
        id: request.id,
        body: {
          text: this.message.value.trim(),
          internal,
          question: !internal && this.question.value,
        },
      });
      this.request.set(saved);
      this.message.reset('');
      this.internal.reset(false);
      this.question.reset(false);
    });
  }

  /**
   * Opens the rent change of the lease with a subletting surcharge from the start of the sublease (requirement 220,
   * decision 631); nothing is stored until the user saves.
   */
  protected async addSurcharge(request: RequestResponse): Promise<void> {
    const lease = this.surchargeLease.hasValue() ? this.surchargeLease.value() : undefined;
    if (!lease) {
      return;
    }
    const { RentTermDialog } = await import('../leases/rent-term-dialog');
    const from = request.payload['from'];
    this.dialog.open(RentTermDialog, {
      ...dialogSize('l'),
      data: {
        leaseId: lease.id,
        template: lease.rentTerms.find((term) => term.current) ?? lease.rentTerms.at(-1),
        ...(typeof from === 'string' ? { validFrom: from } : {}),
        addComponent: { type: 'SUBLETTING_SURCHARGE' },
      },
    });
  }

  /**
   * Asks before approving unusual corrected meter readings (requirement 220, L29); resolves to the confirmed meters,
   * or null if the user cancelled.
   */
  private async confirmUnusual(readings: MeterReadingReview): Promise<Set<number> | null> {
    const unusual = await readings.unusualCorrections();
    if (unusual.length === 0) {
      return new Set();
    }
    const language = this.transloco.getActiveLang();
    const meters = unusual
      .map((u) =>
        this.transloco.translate('requests.readings.confirmUnusual.item', {
          officialId: u.officialId,
          factor: formatDecimal(u.factor, language, 1),
        }),
      )
      .join('; ');
    const confirmed = await confirm(this.dialog, {
      titleKey: 'requests.readings.confirmUnusual.title',
      messageKey: 'requests.readings.confirmUnusual.message',
      messageParams: { meters },
      confirmKey: 'requests.approve',
    });
    return confirmed ? new Set(unusual.map((u) => u.meterId)) : null;
  }

  protected async decide(
    request: RequestResponse,
    approve: boolean,
    readings?: MeterReadingReview,
    details?: RequestDetails,
  ): Promise<void> {
    const answer = this.answer.value.trim();
    this.answerMissing.set(!approve && !answer);
    if (this.answerMissing()) {
      return;
    }
    // Requirement 220: an unusual corrected reading is confirmed first.
    let confirmedMeters = new Set<number>();
    if (approve && request.type === 'METER_READING' && readings) {
      const confirmed = await this.confirmUnusual(readings);
      if (!confirmed) {
        return;
      }
      confirmedMeters = confirmed;
    }
    // Requirement 151: approving asks what has to happen next (not for meter readings, taken over as they are).
    let followUps: FollowUpRequest[] = [];
    if (approve && request.type !== 'METER_READING') {
      const chosen = await firstValueFrom(
        this.dialog
          .open<FollowUpDialog, FollowUpDialogData, FollowUpRequest[]>(FollowUpDialog, {
            data: { type: request.type },
            ...dialogSize('l'),
          })
          .afterClosed(),
      );
      if (!chosen) {
        return;
      }
      followUps = chosen;
    }
    await this.run(async () => {
      const decided = await this.api.invoke(decideRequest, {
        id: request.id,
        body: {
          approve,
          version: request.version,
          ...(followUps.length > 0 ? { followUps } : {}),
          ...(answer ? { answer } : {}),
          ...(approve && readings ? { decision: readings.decisionData(confirmedMeters) } : {}),
          ...(approve && details?.decisionData() ? { decision: details.decisionData() } : {}),
        },
      });
      this.request.set(decided);
      this.answer.reset('');
      this.feedback.saved();
      this.badge.refresh();
    });
  }

  protected async download(
    request: RequestResponse,
    attachment: AttachmentResponse,
  ): Promise<void> {
    await this.run(async () => {
      const content = await this.api.invoke(downloadRequestAttachment, {
        id: request.id,
        documentId: attachment.id,
      });
      saveFile(new Blob([content], { type: attachment.mimeType }), attachment.fileName);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.request.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
