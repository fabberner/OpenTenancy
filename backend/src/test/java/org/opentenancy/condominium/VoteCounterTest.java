package org.opentenancy.condominium;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.opentenancy.condominium.VoteCounter.Choice;
import org.opentenancy.condominium.VoteCounter.ErrorCode;
import org.opentenancy.condominium.VoteCounter.Majority;
import org.opentenancy.condominium.VoteCounter.OwnerVote;
import org.opentenancy.condominium.VoteCounter.Principle;
import org.opentenancy.condominium.VoteCounter.Result;
import org.opentenancy.condominium.VoteCounter.Totals;
import org.opentenancy.condominium.VoteCounter.Unit;
import org.junit.jupiter.api.Test;

/** Hand-calculated votes of the WEG (requirement 031, `phase-6.md` "Vote with head and share principle"). */
class VoteCounterTest {

    private static final long A = 101;
    private static final long B = 102;
    private static final long C = 103;
    private static final long D = 104;

    /** Owners A (W1, 300), B (W2 250 and W3 250), C (W4, 200). */
    private static final List<Unit> UNITS = List.of(unit(1, 300, A), unit(2, 250, B), unit(3, 250, B),
            unit(4, 200, C));

    /** Reference: "renew the roof", A yes, B no (both units), C yes. */
    private static final List<OwnerVote> ROOF = List.of(vote(1, A, Choice.YES), vote(2, B, Choice.NO),
            vote(3, B, Choice.NO), vote(4, C, Choice.YES));

    @Test
    void headPrincipleAcceptsTheReferenceVote() {
        // One vote per owner: yes A + C = 2, no B = 1 (B's two units count once).
        Result result = VoteCounter.count(Principle.HEAD, Majority.SIMPLE, UNITS, ROOF);

        assertThat(result.yes()).isEqualByComparingTo("2");
        assertThat(result.no()).isEqualByComparingTo("1");
        assertThat(result.accepted()).isTrue();
    }

    @Test
    void sharePrincipleRejectsTheReferenceVoteOnATie() {
        // Yes 300 + 200 = 500, no 250 + 250 = 500: no majority.
        Result result = VoteCounter.count(Principle.SHARE, Majority.SIMPLE, UNITS, ROOF);

        assertThat(result.yes()).isEqualByComparingTo("500");
        assertThat(result.no()).isEqualByComparingTo("500");
        assertThat(result.accepted()).isFalse();
    }

    @Test
    void unitPrincipleCountsEveryUnit() {
        // Yes W1 + W4 = 2, no W2 + W3 = 2: tie, rejected.
        Result result = VoteCounter.count(Principle.UNIT, Majority.SIMPLE, UNITS, ROOF);

        assertThat(result.yes()).isEqualByComparingTo("2");
        assertThat(result.no()).isEqualByComparingTo("2");
        assertThat(result.accepted()).isFalse();
    }

    /**
     * Qualified majority (§ 21 (2)): head principle, A yes, B yes, C no: 2 of 3 votes cast is not more than 2/3,
     * rejected although the shares are 800 of 1,000. With C abstaining: 2 of 2 > 2/3 and 800 > 500, accepted.
     * With B abstaining instead: A and C yes = 2 of 2 votes cast, but only 500 of 1,000 shares, rejected.
     */
    @Test
    void qualifiedMajorityNeedsTwoThirdsOfVotesAndHalfOfAllShares() {
        assertThat(VoteCounter.count(Principle.HEAD, Majority.QUALIFIED, UNITS, List.of(vote(1, A, Choice.YES),
                vote(2, B, Choice.YES), vote(3, B, Choice.YES), vote(4, C, Choice.NO))).accepted()).isFalse();

        Result accepted = VoteCounter.count(Principle.HEAD, Majority.QUALIFIED, UNITS, List.of(
                vote(1, A, Choice.YES), vote(2, B, Choice.YES), vote(3, B, Choice.YES), vote(4, C, Choice.ABSTAIN)));
        assertThat(accepted.yesShares()).isEqualByComparingTo("800");
        assertThat(accepted.accepted()).isTrue();

        Result fewShares = VoteCounter.count(Principle.HEAD, Majority.QUALIFIED, UNITS, List.of(
                vote(1, A, Choice.YES), vote(2, B, Choice.ABSTAIN), vote(3, B, Choice.ABSTAIN),
                vote(4, C, Choice.YES)));
        assertThat(fewShares.yesShares()).isEqualByComparingTo("500");
        assertThat(fewShares.accepted()).isFalse();
    }

    @Test
    void unanimousNeedsEveryOwnerNotOnlyThosePresent() {
        // C did not vote: not unanimous although all votes cast are yes.
        assertThat(VoteCounter.count(Principle.HEAD, Majority.UNANIMOUS, UNITS, List.of(vote(1, A, Choice.YES),
                vote(2, B, Choice.YES), vote(3, B, Choice.YES))).accepted()).isFalse();
        assertThat(VoteCounter.count(Principle.HEAD, Majority.UNANIMOUS, UNITS, List.of(vote(1, A, Choice.YES),
                vote(2, B, Choice.YES), vote(3, B, Choice.YES), vote(4, C, Choice.YES))).accepted()).isTrue();
    }

    /**
     * Joint owners C and D of W4 vote differently: W4's vote is invalid (not an abstention). Head principle: A yes,
     * B no, W4 invalid → 1 : 1, rejected; invalid weight 1.
     */
    @Test
    void jointOwnersVotingDifferentlyMakeTheUnitInvalid() {
        List<Unit> units = List.of(unit(1, 300, A), unit(2, 250, B), unit(3, 250, B), unit(4, 200, C, D));
        Result result = VoteCounter.count(Principle.HEAD, Majority.SIMPLE, units, List.of(vote(1, A, Choice.YES),
                vote(2, B, Choice.NO), vote(3, B, Choice.NO), vote(4, C, Choice.YES), vote(4, D, Choice.NO)));

        assertThat(result.invalid()).isEqualByComparingTo("1");
        assertThat(result.yes()).isEqualByComparingTo("1");
        assertThat(result.accepted()).isFalse();
        // A vote of someone who does not own the unit is an error.
        assertThat(VoteCounter.count(Principle.HEAD, Majority.SIMPLE, units, List.of(vote(1, B, Choice.YES)))
                .errors()).containsExactly(ErrorCode.TOO_MANY_VOTES);
    }

    @Test
    void totalsAreCheckedAgainstTheRepresentedVotes() {
        // Share principle: 700 represented, yes 450 + no 250 = 700 → accepted; 800 cast → error.
        BigDecimal represented = BigDecimal.valueOf(700);
        assertThat(VoteCounter.count(Majority.SIMPLE, new Totals(BigDecimal.valueOf(450), BigDecimal.valueOf(250),
                BigDecimal.ZERO, null), represented, BigDecimal.valueOf(1000), BigDecimal.valueOf(1000)).accepted())
                .isTrue();
        Result tooMany = VoteCounter.count(Majority.SIMPLE, new Totals(BigDecimal.valueOf(550),
                BigDecimal.valueOf(250), BigDecimal.ZERO, null), represented, BigDecimal.valueOf(1000),
                BigDecimal.valueOf(1000));
        assertThat(tooMany.errors()).containsExactly(ErrorCode.TOO_MANY_VOTES);
        assertThat(tooMany.accepted()).isFalse();
        assertThat(VoteCounter.count(Majority.QUALIFIED, new Totals(BigDecimal.valueOf(3), BigDecimal.ZERO,
                BigDecimal.ZERO, null), BigDecimal.valueOf(3), BigDecimal.valueOf(3), BigDecimal.valueOf(1000))
                .errors()).containsExactly(ErrorCode.YES_SHARES_MISSING);
    }

    @Test
    void representedWeight() {
        // Head: A, B, C = 3 owners; B's units count once. Share: 1,000.
        assertThat(VoteCounter.weight(Principle.HEAD, UNITS)).isEqualByComparingTo("3");
        assertThat(VoteCounter.weight(Principle.UNIT, UNITS)).isEqualByComparingTo("4");
        assertThat(VoteCounter.weight(Principle.SHARE, UNITS)).isEqualByComparingTo("1000");
    }

    private static Unit unit(long id, int share, Long... owners) {
        return new Unit(id, BigDecimal.valueOf(share), Set.of(owners));
    }

    private static OwnerVote vote(long unit, long owner, Choice choice) {
        return new OwnerVote(unit, owner, choice);
    }
}
