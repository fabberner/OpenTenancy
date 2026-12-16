package org.opentenancy.portal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Status rules of requests (requirement 059, decision 169). */
class RequestStatusTest {

    @Test
    void openingASubmittedRequestPutsItInReview() {
        assertThat(RequestStatus.SUBMITTED.reviewed()).isEqualTo(RequestStatus.IN_REVIEW);
        assertThat(RequestStatus.WAITING_FOR_REQUESTER.reviewed()).isEqualTo(RequestStatus.WAITING_FOR_REQUESTER);
    }

    @Test
    void aQuestionWaitsForTheRequesterUntilTheyAnswer() {
        RequestStatus asked = RequestStatus.IN_REVIEW.asked();
        assertThat(asked).isEqualTo(RequestStatus.WAITING_FOR_REQUESTER);
        assertThat(asked.answered()).isEqualTo(RequestStatus.IN_REVIEW);
        assertThat(RequestStatus.SUBMITTED.answered()).isEqualTo(RequestStatus.SUBMITTED);
    }

    @Test
    void decidedAndWithdrawnRequestsAreFinal() {
        assertThat(RequestStatus.SUBMITTED.open()).isTrue();
        assertThat(RequestStatus.IN_REVIEW.open()).isTrue();
        assertThat(RequestStatus.WAITING_FOR_REQUESTER.open()).isTrue();
        assertThat(RequestStatus.APPROVED.open()).isFalse();
        assertThat(RequestStatus.REJECTED.open()).isFalse();
        assertThat(RequestStatus.WITHDRAWN.open()).isFalse();
    }
}
