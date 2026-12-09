package testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StockSeedTest {

  @Test
  void insertIsTheStockSeedOfTheMigration() {
    assertThat(StockSeed.insert())
        .startsWith("INSERT INTO inventory_stock")
        .endsWith(";")
        .contains("'CL-01-GY'");
  }
}
