package com.tractorstore.order;

import org.springframework.jdbc.core.JdbcTemplate;
import testsupport.StockSeed;

/** Shared state of the order ITs: they commit, so they must leave the migrated data as it was. */
final class OrderTestData {

  private OrderTestData() {}

  /**
   * Also empties {@code event_publication}: with a reused container, a pending publication of an
   * old order would be resubmitted on startup and spoil the next IT (review C10).
   */
  static void restoreSeed(JdbcTemplate jdbc) {
    jdbc.update("delete from event_publication");
    jdbc.update("delete from order_line");
    jdbc.update("delete from order_order");
    jdbc.update("delete from inventory_stock");
    jdbc.update(StockSeed.insert());
  }

  static void setStock(JdbcTemplate jdbc, String sku, int units) {
    jdbc.update("update inventory_stock set stock = ? where sku = ?", units, sku);
  }

  static int stock(JdbcTemplate jdbc, String sku) {
    return jdbc.queryForObject(
        "select stock from inventory_stock where sku = ?", Integer.class, sku);
  }

  static int orderCount(JdbcTemplate jdbc) {
    return jdbc.queryForObject("select count(*) from order_order", Integer.class);
  }

  static String body(String items) {
    return """
        {
          "firstName": "Ada",
          "lastName": "Lovelace",
          "storeId": "store-a",
          "items": %s
        }
        """
        .formatted(items);
  }

  static String line(String sku, int quantity) {
    return "{ \"variantId\": \"%s\", \"quantity\": %d }".formatted(sku, quantity);
  }
}
