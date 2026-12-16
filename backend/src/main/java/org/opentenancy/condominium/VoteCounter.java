package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Counts the votes on an agenda item of a WEG owners' meeting (requirement 031, decision 111), pure. Weights by the
 * voting principle: head (one vote per owner, several units of the same owners count once, joint owners vote
 * together), unit (one vote per unit) or share (the unit's co-ownership share). Abstentions and invalid votes are
 * not counted; joint owners of a unit voting differently make the unit's vote invalid.
 *
 * <ul>
 * <li>simple majority: more yes than no votes;</li>
 * <li>qualified (§ 21 (2) no. 1 WEG): yes more than 2/3 of the votes cast and more than half of all shares;</li>
 * <li>unanimous: every owner of the community voted yes.</li>
 * </ul>
 */
final class VoteCounter {

    private static final MathContext PRECISION = MathContext.DECIMAL64;
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal THREE = BigDecimal.valueOf(3);

    private VoteCounter() {
    }

    enum Principle {
        HEAD,
        UNIT,
        SHARE
    }

    enum Majority {
        SIMPLE,
        QUALIFIED,
        UNANIMOUS
    }

    enum Choice {
        YES,
        NO,
        ABSTAIN
    }

    /** A unit of the community with its share and its owners (contact IDs) on the day of the vote. */
    record Unit(long unitId, BigDecimal share, Set<Long> owners) {

        Unit {
            owners = Set.copyOf(owners);
        }
    }

    /** The vote of one owner for one unit. */
    record OwnerVote(long unitId, long contactId, Choice choice) {
    }

    /** Votes entered as totals in the weight of the principle; {@code yesShares} is needed for QUALIFIED. */
    record Totals(BigDecimal yes, BigDecimal no, BigDecimal abstain, BigDecimal yesShares) {
    }

    enum ErrorCode {
        /** More votes than represented (totals) or a vote for a unit or owner not in the community. */
        TOO_MANY_VOTES,
        /** A qualified majority entered as totals needs the co-ownership shares of the yes votes. */
        YES_SHARES_MISSING
    }

    /**
     * {@code invalid}: weight of votes that do not count (joint owners voting differently); {@code yesShares}: the
     * co-ownership shares of the yes votes; {@code totalShares}: all shares of the community.
     */
    record Result(BigDecimal yes, BigDecimal no, BigDecimal abstain, BigDecimal invalid, BigDecimal yesShares,
            BigDecimal totalShares, boolean accepted, List<ErrorCode> errors) {
    }

    /** Votes per owner. */
    static Result count(Principle principle, Majority majority, List<Unit> units, List<OwnerVote> votes) {
        List<ErrorCode> errors = new ArrayList<>();
        Map<Long, Unit> byId = new LinkedHashMap<>();
        units.forEach(u -> byId.put(u.unitId(), u));
        // The choice of each unit: all its owners who voted agree, otherwise invalid (null).
        Map<Long, Set<Choice>> unitChoices = new LinkedHashMap<>();
        for (OwnerVote vote : votes) {
            Unit unit = byId.get(vote.unitId());
            if (unit == null || !unit.owners().contains(vote.contactId())) {
                errors.add(ErrorCode.TOO_MANY_VOTES);
                continue;
            }
            unitChoices.computeIfAbsent(vote.unitId(), k -> new LinkedHashSet<>()).add(vote.choice());
        }
        BigDecimal totalShares = sum(units.stream().map(Unit::share).toList());

        // Voters: units (UNIT, SHARE) or owner groups (HEAD: the same owners count once for all their units).
        Map<Object, BigDecimal> weights = new LinkedHashMap<>();
        Map<Object, Set<Choice>> choices = new LinkedHashMap<>();
        Map<Object, BigDecimal> shares = new LinkedHashMap<>();
        for (Unit unit : units) {
            Object voter = principle == Principle.HEAD ? unit.owners() : unit.unitId();
            BigDecimal weight = switch (principle) {
                case HEAD, UNIT -> BigDecimal.ONE;
                case SHARE -> unit.share();
            };
            weights.merge(voter, weight, principle == Principle.HEAD ? (a, b) -> a : BigDecimal::add);
            shares.merge(voter, unit.share(), BigDecimal::add);
            Set<Choice> unitChoice = unitChoices.get(unit.unitId());
            if (unitChoice != null) {
                choices.computeIfAbsent(voter, k -> new LinkedHashSet<>()).addAll(unitChoice);
            }
        }
        BigDecimal yes = BigDecimal.ZERO;
        BigDecimal no = BigDecimal.ZERO;
        BigDecimal abstain = BigDecimal.ZERO;
        BigDecimal invalid = BigDecimal.ZERO;
        BigDecimal yesShares = BigDecimal.ZERO;
        int yesVoters = 0;
        for (Map.Entry<Object, Set<Choice>> entry : choices.entrySet()) {
            BigDecimal weight = weights.get(entry.getKey());
            if (entry.getValue().size() > 1) {
                invalid = invalid.add(weight);
                continue;
            }
            switch (entry.getValue().iterator().next()) {
                case YES -> {
                    yes = yes.add(weight);
                    yesShares = yesShares.add(shares.get(entry.getKey()));
                    yesVoters++;
                }
                case NO -> no = no.add(weight);
                case ABSTAIN -> abstain = abstain.add(weight);
            }
        }
        boolean accepted = errors.isEmpty() && switch (majority) {
            case SIMPLE -> yes.compareTo(no) > 0;
            case QUALIFIED -> qualified(yes, no, yesShares, totalShares);
            case UNANIMOUS -> yesVoters == weights.size() && !weights.isEmpty();
        };
        return new Result(yes, no, abstain, invalid, yesShares, totalShares, accepted, List.copyOf(
                new LinkedHashSet<>(errors)));
    }

    /**
     * Votes entered as totals; {@code represented} is the weight present or represented at the meeting and
     * {@code all} the weight of the whole community (for UNANIMOUS).
     */
    static Result count(Majority majority, Totals totals, BigDecimal represented, BigDecimal all,
            BigDecimal totalShares) {
        List<ErrorCode> errors = new ArrayList<>();
        BigDecimal cast = totals.yes().add(totals.no()).add(totals.abstain());
        if (cast.compareTo(represented) > 0) {
            errors.add(ErrorCode.TOO_MANY_VOTES);
        }
        if (majority == Majority.QUALIFIED && totals.yesShares() == null) {
            errors.add(ErrorCode.YES_SHARES_MISSING);
        }
        BigDecimal yesShares = totals.yesShares() == null ? BigDecimal.ZERO : totals.yesShares();
        boolean accepted = errors.isEmpty() && switch (majority) {
            case SIMPLE -> totals.yes().compareTo(totals.no()) > 0;
            case QUALIFIED -> qualified(totals.yes(), totals.no(), yesShares, totalShares);
            case UNANIMOUS -> totals.yes().compareTo(all) == 0 && totals.no().signum() == 0
                    && totals.abstain().signum() == 0;
        };
        return new Result(totals.yes(), totals.no(), totals.abstain(), BigDecimal.ZERO, yesShares, totalShares,
                accepted, List.copyOf(errors));
    }

    /** More than 2/3 of the votes cast (yes and no) and more than half of all co-ownership shares. */
    private static boolean qualified(BigDecimal yes, BigDecimal no, BigDecimal yesShares, BigDecimal totalShares) {
        BigDecimal cast = yes.add(no);
        boolean twoThirds = cast.signum() > 0 && yes.multiply(THREE).compareTo(cast.multiply(TWO)) > 0;
        boolean half = yesShares.multiply(TWO).compareTo(totalShares) > 0;
        return twoThirds && half;
    }

    /** The weight of the units by the principle, e.g. what is represented at a meeting. */
    static BigDecimal weight(Principle principle, List<Unit> units) {
        return switch (principle) {
            case HEAD -> BigDecimal.valueOf(units.stream().map(Unit::owners).distinct().count());
            case UNIT -> BigDecimal.valueOf(units.size());
            case SHARE -> sum(units.stream().map(Unit::share).toList());
        };
    }

    /** Share of the represented weight in the whole, e.g. 0.75 (for information, no quorum since 2020). */
    static BigDecimal ratio(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? BigDecimal.ZERO : part.divide(whole, PRECISION);
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
