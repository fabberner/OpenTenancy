package org.opentenancy.portal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.opentenancy.documents.RequestAttachments;
import org.opentenancy.documents.RequestAttachments.Attachment;
import org.opentenancy.portal.PortalRequestRepository.Message;
import org.opentenancy.portal.PortalRequestRepository.StoredRequest;
import org.opentenancy.portal.PortalRequestService.RequestView;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.tickets.RequestTasks.FollowUp;
import org.opentenancy.tickets.RequestTasks.FollowUpTask;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

/** Requests and responses of the request endpoints of portal and staff (requirement 059). */
final class RequestApi {

    private RequestApi() {
    }

    record RequestCreate(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull RequestType type,
            @Schema(description = "The lease the request is about (tenants)") Long leaseId,
            @Schema(description = "The property the request is about (owners)") Long propertyId,
            @Schema(description = "The unit the request is about (owners)") Long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The data of the type, e.g. {\"text\": …}")
            @NotNull JsonNode payload) {

        @Override
        public String toString() {
            return "RequestCreate[type=" + type + ", redacted]";
        }
    }

    record MessageRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 4000) String text) {

        @Override
        public String toString() {
            return "MessageRequest[redacted]";
        }
    }

    record StaffMessageRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 4000) String text,
            @Schema(description = "Internal note, never shown in the portal") Boolean internal,
            @Schema(description = "A question the requester has to answer") Boolean question) {

        boolean isInternal() {
            return Boolean.TRUE.equals(internal);
        }

        boolean isQuestion() {
            return Boolean.TRUE.equals(question);
        }

        @Override
        public String toString() {
            return "StaffMessageRequest[internal=" + internal + ", redacted]";
        }
    }

    record VersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record DecisionRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean approve,
            @Schema(description = "Required for rejections; shown to the requester") @Size(max = 4000) String answer,
            @Schema(description = "Decision data of the type, e.g. a corrected value") JsonNode decision,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version,
            @Schema(description = "Follow-up tasks created with an approval (requirement 151)")
            @Valid @Size(max = 10) List<FollowUpRequest> followUps) {

        List<FollowUp> followUpList() {
            return followUps == null ? List.of()
                    : followUps.stream().map(f -> new FollowUp(f.title(), f.assigneeId(), f.dueDate())).toList();
        }

        @Override
        public String toString() {
            return "DecisionRequest[approve=" + approve + ", redacted]";
        }
    }

    /** A follow-up task: without assignee the property's responsible user, without date in 7 days. */
    record FollowUpRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String title,
            Long assigneeId,
            LocalDate dueDate) {

        @Override
        public String toString() {
            return "FollowUpRequest[dueDate=" + dueDate + ", redacted]";
        }
    }

    record FollowUpTaskResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean done,
            Long assigneeId,
            String assigneeName) {

        static FollowUpTaskResponse of(FollowUpTask t) {
            return new FollowUpTaskResponse(t.id(), t.title(), t.dueDate(), t.done(), t.assigneeId(),
                    t.assigneeName());
        }

        @Override
        public String toString() {
            return "FollowUpTaskResponse[id=" + id + ", redacted]";
        }
    }

    record AttachmentForm(
            @Schema(requiredMode = RequiredMode.REQUIRED, type = "string", format = "binary")
            @NotNull MultipartFile file) {

        byte[] bytes() {
            if (file.getSize() > RequestAttachments.MAX_BYTES) {
                throw new FieldValidationException("file", "FileSize");
            }
            try {
                return file.getBytes();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public String toString() {
            return "AttachmentForm[redacted]";
        }
    }

    record AttachmentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mimeType,
            @Schema(requiredMode = RequiredMode.REQUIRED) long sizeBytes,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt) {

        static AttachmentResponse of(Attachment a) {
            return new AttachmentResponse(a.id(), a.fileName(), a.mimeType(), a.sizeBytes(), a.createdAt());
        }

        @Override
        public String toString() {
            return "AttachmentResponse[id=" + id + ", redacted]";
        }
    }

    record RequestMessageResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String text,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Internal note (staff only)") boolean internal,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "A question to the requester")
            boolean question,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean fromRequester,
            @Schema(description = "Requester or staff member; empty in the portal for staff") String authorName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(description = "Staff member who wrote it, for the profile picture; empty in the portal (decision 342)")
            Long authorUserId) {

        static RequestMessageResponse of(Message m, boolean portal) {
            return new RequestMessageResponse(m.id(), m.text(), m.internal(), m.question(), m.fromRequester(),
                    portal && !m.fromRequester() ? null : m.authorName(), m.createdAt(),
                    portal ? null : m.authorUserId());
        }

        @Override
        public String toString() {
            return "RequestMessageResponse[id=" + id + ", redacted]";
        }
    }

    /** One row of the staff list. */
    record RequestSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            String propertyName,
            Long unitId,
            String unitName,
            Long leaseId,
            String leaseReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant submittedAt,
            Instant decidedAt,
            @Schema(description = "The beginning of the message of an other request (requirement 151)") String preview,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Open follow-up tasks of an approved request")
            int openTasks) {

        private static final int PREVIEW_LENGTH = 160;

        static RequestSummaryResponse of(StoredRequest r, int openTasks) {
            return new RequestSummaryResponse(r.id(), r.type(), r.status(), r.contactId(), r.contactName(),
                    r.object().propertyId(), r.propertyName(), r.object().unitId(), r.unitName(),
                    r.object().leaseId(), r.leaseReference(), r.submittedAt(), r.decidedAt(), preview(r), openTasks);
        }

        private static String preview(StoredRequest r) {
            JsonNode text = r.type() == RequestType.OTHER && r.payload() != null ? r.payload().get("text") : null;
            if (text == null || !text.isString()) {
                return null;
            }
            String value = text.asString().strip().replaceAll("\\s+", " ");
            return value.length() <= PREVIEW_LENGTH ? value : value.substring(0, PREVIEW_LENGTH - 1).strip() + "…";
        }

        @Override
        public String toString() {
            return "RequestSummaryResponse[id=" + id + ", redacted]";
        }
    }

    /** A request for staff with all messages, internal notes included. */
    record RequestResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            String propertyName,
            Long unitId,
            String unitName,
            Long leaseId,
            String leaseReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) JsonNode payload,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant submittedAt,
            String decidedBy,
            Instant decidedAt,
            String answer,
            @Schema(description = "What the approval created or changed, e.g. CONTACT") String resultType,
            Long resultId,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Only administrators and property managers decide (decision 171)")
            boolean legalDeclaration,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<RequestMessageResponse> messages,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<AttachmentResponse> attachments,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Follow-up tasks (requirement 151)")
            List<FollowUpTaskResponse> followUps,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static RequestResponse of(RequestView v) {
            StoredRequest r = v.request();
            return new RequestResponse(r.id(), r.type(), r.status(), r.contactId(), r.contactName(),
                    r.object().propertyId(), r.propertyName(), r.object().unitId(), r.unitName(),
                    r.object().leaseId(), r.leaseReference(), r.payload(), r.submittedAt(), r.decidedBy(),
                    r.decidedAt(), r.answer(), r.resultType(), r.resultId(), v.legalDeclaration(),
                    v.messages().stream().map(m -> RequestMessageResponse.of(m, false)).toList(),
                    v.attachments().stream().map(AttachmentResponse::of).toList(),
                    v.followUps().stream().map(FollowUpTaskResponse::of).toList(), r.version());
        }

        @Override
        public String toString() {
            return "RequestResponse[id=" + id + ", redacted]";
        }
    }

    /** A request as the portal shows it: no internal notes, no staff names, no internal references. */
    record PortalRequestResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestStatus status,
            String propertyName,
            String unitName,
            String leaseReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) JsonNode payload,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant submittedAt,
            Instant decidedAt,
            String answer,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Sent by the portal user (else by a co-tenant of the lease)") boolean mine,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<RequestMessageResponse> messages,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<AttachmentResponse> attachments,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static PortalRequestResponse of(RequestView v) {
            StoredRequest r = v.request();
            return new PortalRequestResponse(r.id(), r.type(), r.status(), r.propertyName(), r.unitName(),
                    r.leaseReference(), r.payload(), r.submittedAt(), r.decidedAt(), r.answer(), v.mine(),
                    v.messages().stream().map(m -> RequestMessageResponse.of(m, true)).toList(),
                    v.attachments().stream().map(AttachmentResponse::of).toList(), r.version());
        }

        @Override
        public String toString() {
            return "PortalRequestResponse[id=" + id + ", redacted]";
        }
    }

    record PortalRequestSummary(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) RequestStatus status,
            String propertyName,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant submittedAt,
            Instant decidedAt) {

        static PortalRequestSummary of(StoredRequest r) {
            return new PortalRequestSummary(r.id(), r.type(), r.status(), r.propertyName(), r.unitName(),
                    r.submittedAt(), r.decidedAt());
        }
    }

    record RequestCountResponse(@Schema(requiredMode = RequiredMode.REQUIRED) int open) {
    }

    /** The file of an attachment, never shown inline. */
    static ResponseEntity<InputStreamResource> download(SharedContent content) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.mimeType()))
                .contentLength(content.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(content.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new InputStreamResource(content.stream()));
    }
}
