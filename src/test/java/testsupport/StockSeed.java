package testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stock seed shared by the ITs of several modules. Lives outside {@code com.tractorstore} (like
 * {@code archfixtures}) so neither Modulith nor ArchUnit treat it as part of a module.
 */
public final class StockSeed {

  private static final Path STOCK_MIGRATION =
      Path.of("src/main/resources/db/migration/V4__inventory_stock.sql");

  /**
   * The {@code INSERT} of the migration itself, as {@code scripts/reset-demo-stock.sh} does: a
   * later seed change cannot leave the ITs restoring old values (review PR #5 A13).
   */
  private static final String INSERT = read();

  private StockSeed() {}

  public static String insert() {
    return INSERT;
  }

  private static String read() {
    try {
      Matcher insert =
          Pattern.compile("(?s)INSERT INTO inventory_stock.*?;")
              .matcher(Files.readString(STOCK_MIGRATION));
      if (!insert.find()) {
        throw new IllegalStateException("No INSERT INTO inventory_stock in " + STOCK_MIGRATION);
      }
      return insert.group();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
