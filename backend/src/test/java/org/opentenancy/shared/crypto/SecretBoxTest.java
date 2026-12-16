package org.opentenancy.shared.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SecretBoxTest {

    @Test
    void encryptsWithANewNonceAndDecryptsWithTheSameKeyOnly() {
        SecretBox box = new SecretBox("installation secret");
        String first = box.encrypt("app-password");
        String second = box.encrypt("app-password");
        assertThat(first).startsWith("v1:").isNotEqualTo(second).doesNotContain("app-password");
        assertThat(box.decrypt(first)).isEqualTo("app-password");
        SecretBox other = new SecretBox("another secret");
        assertThatThrownBy(() -> other.decrypt(first)).isInstanceOf(SecretUnreadableException.class);
        assertThat(other.readable(first)).isFalse();
        assertThat(box.readable(first)).isTrue();
    }

    @Test
    void aLinkWhoseKeyIsGoneIsNotShownInsteadOfFailing() {
        LinkTokens.Token token = new LinkTokens(new SecretBox("a long random secret")).create();
        assertThat(new LinkTokens(new SecretBox("another secret")).decrypt(token.encrypted())).isEmpty();
        assertThat(new LinkTokens(new SecretBox("a long random secret")).decrypt(token.encrypted()))
                .contains(token.value());
    }

    @Test
    void withoutAKeyNothingIsEncrypted() {
        SecretBox box = new SecretBox("");
        assertThat(box.available()).isFalse();
        assertThat(box.readable("v1:AAAA")).isFalse();
        assertThatThrownBy(() -> box.encrypt("x")).isInstanceOf(IllegalStateException.class);
    }
}
