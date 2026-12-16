package org.opentenancy.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Set;

import org.opentenancy.documents.DocumentArchive.Attachment;
import org.opentenancy.mail.MailConnector.MailProblem;
import org.opentenancy.shared.api.FieldValidationException;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.junit.jupiter.api.Test;

/** Moving a message depends on what the server can (requirement 218); the attachment limit of sending. */
class MailConnectorTest {

    private final IMAPFolder source = mock(IMAPFolder.class);
    private final Message message = mock(Message.class);
    private final Folder target = mock(Folder.class);

    @Test
    void withMoveTheServerMovesInOneStep() throws Exception {
        MailConnector.move(source, message, target, Set.of("MOVE", "UIDPLUS")::contains);
        verify(source).moveUIDMessages(new Message[] {message}, target);
        verify(source, never()).expunge(any(Message[].class));
    }

    @Test
    void withUidPlusOnlyThisMessageIsCopiedAndExpunged() throws Exception {
        MailConnector.move(source, message, target, Set.of("UIDPLUS")::contains);
        verify(source).copyUIDMessages(new Message[] {message}, target);
        verify(source).setFlags(new Message[] {message}, new Flags(Flags.Flag.DELETED), true);
        verify(source).expunge(new Message[] {message});
        verify(source, never()).moveUIDMessages(any(), any());
    }

    @Test
    void withoutEitherNothingIsTouched() throws Exception {
        assertThatThrownBy(() -> MailConnector.move(source, message, target, Set.<String>of()::contains))
                .isInstanceOfSatisfying(MailProblem.class,
                        e -> assertThat(e.kind()).isEqualTo(MailProblem.Kind.MOVE_UNSUPPORTED));
        verify(source, never()).copyUIDMessages(any(), any());
        verify(source, never()).expunge(any(Message[].class));
        verify(source, never()).expunge();
    }

    @Test
    void attachmentsOfMoreThanTwentyMegabytesAreRefused() {
        Attachment twelve = new Attachment("a.pdf", "application/pdf", new byte[12 * 1024 * 1024]);
        MailSendService.requireSize(List.of(twelve), "forward");
        assertThatThrownBy(() -> MailSendService.requireSize(List.of(twelve, twelve), "forward"))
                .isInstanceOfSatisfying(FieldValidationException.class, e -> {
                    assertThat(e.field()).isEqualTo("forward");
                    assertThat(e.code()).isEqualTo("AttachmentsTooLarge");
                });
    }
}
