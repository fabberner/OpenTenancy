import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  HandoverProblemResponse,
  HandoverResponse,
  completeHandoverProtocol,
  createTicketsFromHandover,
  downloadDocument,
  emailHandoverProtocol,
  getHandoverProtocol,
  getLease,
  listHandoverProblems,
  saveHandoverProtocol,
  uploadHandoverPhoto,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { currentTenants, placeOf } from '../calendar/object-appointments';
import { dialogSize } from '../../core/dialog/dialog-size';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { EmailFeedback } from '../letters/letters';
import {
  CONDITIONS,
  DEFAULT_ITEMS,
  EditableProtocol,
  KEY_TYPES,
  editable,
  forwardingAddressErrors,
  problemText,
  request,
} from './handover';
import { HandoverRegisterKeys } from '../keys/handover-register-keys';
import { SignaturePad } from './signature-pad';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Notify } from '../../core/notify';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/**
 * Records a handover protocol on a tablet (requirement 020): participants, rooms with items and
 * photos, meter readings, keys, forwarding address and signatures; completion locks it.
 */
@Component({
  selector: 'ot-handover-editor-page',
  imports: [
    PageHeader,
    EmptyState,
    Notice,
    Status,
    SectionHeader,
    HandoverRegisterKeys,
    MatTooltipModule,
    DATE_PICKER,
    HelpLink,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
    SignaturePad,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './handover-editor-page.html',
  styleUrls: ['../properties/property-detail-page.scss', './handover-editor-page.scss'],
})
export class HandoverEditorPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly emails = inject(EmailFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  protected readonly protocol = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getHandoverProtocol, params),
  });
  /** The copy being edited. */
  protected readonly draft = signal<EditableProtocol | null>(null);
  protected readonly problems = signal<readonly HandoverProblemResponse[]>([]);
  protected readonly busy = signal(false);
  protected readonly dirty = signal(false);
  protected readonly readOnly = computed(() => {
    const p = this.draft();
    return (
      !p || p.status === 'COMPLETED' || p.propertyArchived || !this.currentUser.canEditMasterData()
    );
  });
  protected readonly defects = computed(
    () =>
      this.draft()
        ?.rooms.flatMap((r) => r.items)
        .filter((i) => i.condition === 'DEFECT' && !i.ticketId).length ?? 0,
  );
  protected readonly conditions = CONDITIONS;
  protected readonly keyTypes = KEY_TYPES;
  protected readonly formatDate = formatDate;
  /** Format errors of the forwarding address, shown below the fields. */
  protected readonly forwardingErrors = computed(() => {
    const p = this.draft();
    return p ? forwardingAddressErrors(p.forwardingAddress) : {};
  });

  constructor() {
    effect(() => {
      if (this.protocol.hasValue()) {
        const loaded = this.protocol.value();
        untracked(() => this.apply(loaded));
      }
    });
  }

  protected defectCount(room: EditableProtocol['rooms'][number]): number {
    return room.items.filter((i) => i.condition === 'DEFECT').length;
  }

  protected problemText(problem: HandoverProblemResponse) {
    return problemText(problem, this.draft()!);
  }

  /** Marks the protocol changed and refreshes the view of the mutable copy. */
  protected changed(): void {
    this.dirty.set(true);
    this.draft.update((p) => (p ? { ...p } : p));
  }

  protected addRoom(): void {
    this.draft()!.rooms.push({
      name: this.transloco.translate('handover.newRoom'),
      items: DEFAULT_ITEMS.map((name) => ({ name, condition: 'NOT_CHECKED', photoIds: [] })),
    });
    this.changed();
  }

  protected removeRoom(index: number): void {
    this.draft()!.rooms.splice(index, 1);
    this.changed();
  }

  protected addWitness(): void {
    this.draft()!.participants.push({ name: '', role: 'WITNESS' });
    this.changed();
  }

  protected removeParticipant(index: number): void {
    this.draft()!.participants.splice(index, 1);
    this.changed();
  }

  protected sign(index: number, signature: string | undefined): void {
    const participant = this.draft()!.participants[index];
    participant.signature = signature;
    participant.signedAt = signature ? new Date().toISOString() : undefined;
    this.changed();
  }

  protected addKey(): void {
    this.draft()!.keys.push({ type: 'APARTMENT', count: 1 });
    this.changed();
  }

  protected removeKey(index: number): void {
    this.draft()!.keys.splice(index, 1);
    this.changed();
  }

  /** Uploads a photo (tablet camera) and adds it to the item; the draft is saved right away. */
  protected async addPhoto(
    roomIndex: number,
    itemIndex: number,
    input: HTMLInputElement,
  ): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    this.busy.set(true);
    try {
      const { documentId } = await this.api.invoke(uploadHandoverPhoto, {
        id: this.draft()!.id,
        body: { file },
      });
      this.draft()!.rooms[roomIndex].items[itemIndex].photoIds.push(documentId);
      this.changed();
      await this.saveNow();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocol.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async openDocument(documentId: number, fileName: string): Promise<void> {
    try {
      saveFile(await this.api.invoke(downloadDocument, { id: documentId }), fileName);
    } catch {
      this.notify.error(this.transloco.translate('common.errors.loadFailed'));
    }
  }

  /** "Move-in handover Lindenhof-03": the title of an appointment or offer for the handover (requirement 216). */
  private appointmentTitle(protocol: HandoverResponse): string {
    const kind = this.transloco.translate('appointments.handoverTitle.' + protocol.kind);
    return protocol.leaseReference ? `${kind} ${protocol.leaseReference}` : kind;
  }

  /**
   * An appointment for the handover (requirement 216, decisions 482, 615): the address and units as place, the
   * current tenants of the lease as contacts.
   */
  protected async planAppointment(protocol: HandoverResponse): Promise<void> {
    try {
      const lease = await this.api.invoke(getLease, { id: protocol.leaseId });
      const [{ openAppointmentDialog }, place] = await Promise.all([
        import('../calendar/appointment-dialog'),
        placeOf(this.api, lease.propertyId, ...lease.units.map((u) => u.name)),
      ]);
      openAppointmentDialog(this.dialog, {
        title: this.appointmentTitle(protocol),
        place,
        links: {
          handoverProtocolId: protocol.id,
          leaseId: protocol.leaseId,
          propertyId: lease.propertyId,
        },
        contacts: currentTenants(lease.parties),
      });
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocol.reload());
    }
  }

  /** Time slots the tenants choose from in the portal (decision 486), linked to the protocol. */
  protected async offerAppointments(protocol: HandoverResponse): Promise<void> {
    try {
      const lease = await this.api.invoke(getLease, { id: protocol.leaseId });
      const [{ OfferDialog }, place] = await Promise.all([
        import('../calendar/offer-dialog'),
        placeOf(this.api, lease.propertyId, ...lease.units.map((u) => u.name)),
      ]);
      this.dialog.open(OfferDialog, {
        ...dialogSize('m'),
        data: {
          leaseId: protocol.leaseId,
          handoverProtocolId: protocol.id,
          title: this.appointmentTitle(protocol),
          place,
        },
      });
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocol.reload());
    }
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    try {
      await this.saveNow();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocol.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async complete(withoutSignatures: boolean): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'handover.complete.title',
      messageKey: withoutSignatures ? 'handover.complete.paper' : 'handover.complete.message',
      confirmKey: 'handover.complete.confirm',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      if (this.dirty()) {
        await this.saveNow();
      }
      const completed = await this.api.invoke(completeHandoverProtocol, {
        id: this.draft()!.id,
        body: { version: this.draft()!.version, withoutSignatures },
      });
      this.apply(completed);
      this.feedback.saved();
    } catch (error) {
      await this.loadProblems();
      this.feedback.failed(error, undefined, () => this.protocol.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async email(): Promise<void> {
    this.busy.set(true);
    try {
      const result = await this.api.invoke(emailHandoverProtocol, { id: this.draft()!.id });
      this.emails.queued(result.withoutEmail);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocol.reload());
    } finally {
      this.busy.set(false);
    }
  }

  /** One ticket per defect (decision 67). */
  protected async defectsToTickets(): Promise<void> {
    this.busy.set(true);
    try {
      const tickets = await this.api.invoke(createTicketsFromHandover, {
        protocolId: this.draft()!.id,
      });
      this.notify.confirm(
        this.transloco.translate('handover.ticketsCreated', { count: tickets.length }),
      );
      this.protocol.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocol.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private async saveNow(): Promise<void> {
    const saved = await this.api.invoke(saveHandoverProtocol, {
      id: this.draft()!.id,
      body: request(this.draft()!),
    });
    this.apply(saved);
  }

  private apply(protocol: HandoverResponse): void {
    this.draft.set(editable(protocol));
    this.dirty.set(false);
    void this.loadProblems();
  }

  private async loadProblems(): Promise<void> {
    const p = this.draft();
    if (p?.status !== 'DRAFT') {
      this.problems.set([]);
      return;
    }
    try {
      this.problems.set(await this.api.invoke(listHandoverProblems, { id: p.id }));
    } catch {
      this.problems.set([]);
    }
  }
}
