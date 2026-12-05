package com.tractorstore.cart;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import testsupport.StockSeed;

/** Shared state of the cart ITs: they commit, so they must leave the migrated data as it was. */
final class CartTestData {

  private CartTestData() {}

  /**
   * Also empties the orders and {@code event_publication}: with a reused container, a pending
   * publication of an old order would be resubmitted on startup and spoil the next IT (review C10).
   */
  static void clean(JdbcTemplate jdbc) {
    jdbc.update("delete from event_publication");
    jdbc.update("delete from order_line");
    jdbc.update("delete from order_order");
    jdbc.update("delete from cart_line");
    jdbc.update("delete from cart_cart");
    jdbc.update("delete from inventory_stock");
    jdbc.update(StockSeed.insert());
  }

  static void seedLine(JdbcTemplate jdbc, UUID session, String sku, int quantity, Instant addedAt) {
    jdbc.update("insert into cart_cart (session_id) values (?) on conflict do nothing", session);
    jdbc.update(
        "insert into cart_line (session_id, sku, quantity, added_at) values (?, ?, ?, ?)",
        session,
        sku,
        quantity,
        Timestamp.from(addedAt));
  }

  static void setStock(JdbcTemplate jdbc, String sku, int units) {
    jdbc.update("update inventory_stock set stock = ? where sku = ?", units, sku);
  }

  static void deleteStock(JdbcTemplate jdbc, String sku) {
    jdbc.update("delete from inventory_stock where sku = ?", sku);
  }

  /** {@code sku} and {@code quantity} of the session lines, in cart order (SC-004). */
  static List<Map<String, Object>> lines(JdbcTemplate jdbc, UUID session) {
    return jdbc.queryForList(
        "select sku, quantity from cart_line where session_id = ? order by added_at, sku", session);
  }
}
