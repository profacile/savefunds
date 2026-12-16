package be.profacile.savefunds.domain.service;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public record BnbFinancialHealth(String reference, LocalDate periodStart, LocalDate periodEnd, String model, String pdfUrl,
                                 List<Indicator> indicators) {
    @JsonProperty
    public String methodVersion() {
        return "SaveFunds 1.0";
    }

    @JsonProperty
    public Integer score() {
        if (indicators.size() != Dimension.values().length
                || indicators.stream().map(Indicator::points).anyMatch(Objects::isNull)) {
            return null;
        }
        return indicators.stream().mapToInt(Indicator::points).sum();
    }

    public enum Dimension {
        CASH(List.of(new Step(0, 0), new Step(20, 10), new Step(50, 18), new Step(100, 25))),
        LIQUIDITY(List.of(new Step(0, 0), new Step(75, 8), new Step(100, 15), new Step(150, 25))),
        SOLVENCY(List.of(new Step(0, 0), new Step(10, 8), new Step(20, 15), new Step(40, 25))),
        PROFITABILITY(List.of(new Step(-10, 0), new Step(0, 8), new Step(5, 17), new Step(10, 25)));

        private final List<Step> scale;

        Dimension(List<Step> scale) {
            this.scale = scale;
        }

        private int points(BigDecimal ratio) {
            Step lower = scale.getFirst();
            if (ratio.compareTo(BigDecimal.valueOf(lower.percent())) <= 0) {
                return lower.points();
            }
            for (Step upper : scale.subList(1, scale.size())) {
                if (ratio.compareTo(BigDecimal.valueOf(upper.percent())) <= 0) {
                    BigDecimal increment = ratio.subtract(BigDecimal.valueOf(lower.percent()))
                            .multiply(BigDecimal.valueOf(upper.points() - lower.points()))
                            .divide(BigDecimal.valueOf(upper.percent() - lower.percent()), 0, RoundingMode.HALF_UP);
                    return lower.points() + increment.intValueExact();
                }
                lower = upper;
            }
            return lower.points();
        }
    }

    public record Step(int percent, int points) {}

    public record Indicator(Dimension key, String numeratorCode, BigDecimal numerator,
                            String denominatorCode, BigDecimal denominator, BigDecimal percent,
                            Integer points, List<Step> scale, String unavailableReason) {
        public static Indicator of(Dimension key, String numeratorCode, BigDecimal numerator,
                                   String denominatorCode, BigDecimal denominator) {
            String reason = null;
            if (numerator == null || denominator == null) {
                reason = "Une rubrique nécessaire est absente du dépôt.";
            } else if (denominator.signum() <= 0) {
                reason = "Le dénominateur est nul ou négatif.";
            }
            BigDecimal percent = reason == null
                    ? numerator.movePointRight(2).divide(denominator, 2, RoundingMode.HALF_UP)
                    : null;
            return new Indicator(key, numeratorCode, numerator, denominatorCode, denominator, percent,
                    percent == null ? null : key.points(percent), key.scale, reason);
        }
    }
}
