package be.profacile.savefunds.service;

import be.profacile.savefunds.domain.service.BnbFinancialHealth;
import be.profacile.savefunds.domain.service.BnbFinancialHealth.Dimension;
import be.profacile.savefunds.domain.service.BnbFinancialHealth.Indicator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BnbFinancialHealthTest {
    @Test
    void sumsTheFourExplainedSubscores() throws Exception {
        var report = report(
                indicator(Dimension.CASH, "35", "100"),
                indicator(Dimension.LIQUIDITY, "125", "100"),
                indicator(Dimension.SOLVENCY, "40", "100"),
                indicator(Dimension.PROFITABILITY, "-5", "100"));

        assertThat(report.indicators()).extracting(Indicator::points).containsExactly(14, 20, 25, 4);
        assertThat(report.score()).isEqualTo(63);
        var json = new ObjectMapper().valueToTree(report);
        assertThat(json.get("score").asInt()).isEqualTo(63);
        assertThat(json.get("methodVersion").asText()).isEqualTo("SaveFunds 1.0");
    }

    @Test
    void preservesUnknownsAndDistinguishesThemFromZeroPoints() {
        var zero = indicator(Dimension.CASH, "0", "100");
        var missing = Indicator.of(Dimension.LIQUIDITY, "29/58", null, "42/48", BigDecimal.TEN);
        var zeroDivisor = indicator(Dimension.SOLVENCY, "50", "0");
        var loss = indicator(Dimension.PROFITABILITY, "-20", "100");

        assertThat(zero.points()).isZero();
        assertThat(loss.points()).isZero();
        assertThat(missing.points()).isNull();
        assertThat(missing.unavailableReason()).contains("absente");
        assertThat(zeroDivisor.unavailableReason()).contains("nul");
        assertThat(report(zero, missing, zeroDivisor, loss).score()).isNull();
    }

    private static Indicator indicator(Dimension dimension, String numerator, String denominator) {
        return Indicator.of(dimension, "numerator", new BigDecimal(numerator), "denominator", new BigDecimal(denominator));
    }

    private static BnbFinancialHealth report(Indicator... indicators) {
        return new BnbFinancialHealth("deposit", null, null, "micro", null, List.of(indicators));
    }
}
