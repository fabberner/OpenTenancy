package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.HeatingCostCalculator.HeatingSystem;
import org.opentenancy.accounting.HeatingRepository.SetupData;
import org.opentenancy.accounting.HeatingRepository.SetupRow;
import org.opentenancy.accounting.HeatingRepository.Stock;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Heating setups and fuel stocks of properties (requirement 028, decisions 96–98). */
@Service
@Transactional
class HeatingService {

    private final HeatingRepository heating;
    private final StatementRepository statements;
    private final Jurisdictions jurisdictions;

    HeatingService(HeatingRepository heating, StatementRepository statements, Jurisdictions jurisdictions) {
        this.jurisdictions = jurisdictions;
        this.heating = heating;
        this.statements = statements;
    }

    @Transactional(readOnly = true)
    List<SetupRow> setups(long propertyId) {
        requireProperty(propertyId);
        return heating.setups(propertyId);
    }

    SetupRow create(long propertyId, SetupData data) {
        requireChangeable(propertyId);
        validate(propertyId, data);
        try {
            return heating.setup(heating.insertSetup(propertyId, data)).orElseThrow();
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
    }

    SetupRow update(long id, int version, SetupData data) {
        SetupRow setup = heating.setup(id).orElseThrow(HeatingService::notFound);
        requireChangeable(setup.propertyId());
        validate(setup.propertyId(), data);
        try {
            if (!heating.updateSetup(id, version, data)) {
                throw new ConcurrentModificationException();
            }
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        return heating.setup(id).orElseThrow();
    }

    void delete(long id, int version) {
        SetupRow setup = heating.setup(id).orElseThrow(HeatingService::notFound);
        requireChangeable(setup.propertyId());
        if (!heating.deleteSetup(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    @Transactional(readOnly = true)
    List<Stock> stocks(long propertyId) {
        requireProperty(propertyId);
        return heating.stocks(propertyId);
    }

    Stock addStock(long propertyId, LocalDate date, BigDecimal quantity) {
        requireChangeable(propertyId);
        try {
            long id = heating.insertStock(propertyId, date, quantity);
            return heating.stocks(propertyId).stream().filter(s -> s.id() == id).findFirst().orElseThrow();
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("date", "Unique");
        }
    }

    void deleteStock(long propertyId, long id, int version) {
        requireChangeable(propertyId);
        if (!heating.deleteStock(propertyId, id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * Consumption shares for the parts the system has – 50–70 % in Germany (decision 97), 0–100 % elsewhere
     * (decision 201); the heat meter of a building.
     */
    private void validate(long propertyId, SetupData d) {
        HeatingCostLaw law = HeatingCostLaw.of(jurisdictions.ofProperty(propertyId));
        if (d.system() != HeatingSystem.HOT_WATER && !law.allowedShare(d.heatingPercent())) {
            throw new FieldValidationException("heatingPercent", "ConsumptionShare");
        }
        if (d.system() != HeatingSystem.HEATING && !law.allowedShare(d.hotWaterPercent())) {
            throw new FieldValidationException("hotWaterPercent", "ConsumptionShare");
        }
        if (d.hotWaterHeatMeterId() != null && !heating.buildingMeterOfProperty(d.hotWaterHeatMeterId(), propertyId)) {
            throw new FieldValidationException("hotWaterHeatMeterId", "HeatMeterOfProperty");
        }
    }

    private void requireProperty(long propertyId) {
        statements.propertyArchived(propertyId).orElseThrow(HeatingService::notFound);
    }

    private void requireChangeable(long propertyId) {
        if (statements.propertyArchived(propertyId).orElseThrow(HeatingService::notFound)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
