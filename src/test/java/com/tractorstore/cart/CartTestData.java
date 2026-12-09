package com.tractorstore.cart;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import testsupport.StockSeed;

/** Shared state of the cart ITs: they commit, so they must leave the migrated data as it was. */
public final class CartTestData {

  /**
   * Variants of the catalog migration (V3); price, names and image are read from it, not copied.
   */
  static final String FIRST_SKU = "CL-01-GR";

  static final String SECOND_SKU = "AU-07-YE";
  static final String THIRD_SKU = "CL-02-BL";

  /** A variant as the migrated catalog holds it. */
  record SeededVariant(
      String sku, String productId, String productName, BigDecimal price, String image) {}

  private CartTestData() {}

  static SeededVariant variant(JdbcTemplate jdbc, String sku) {
    return jdbc.queryForObject(
        "select v.sku, v.product_id, p.name, v.price, v.image"
            + " from catalog_variant v join catalog_product p on p.id = v.product_id"
            + " where v.sku = ?",
        (rs, row) ->
            new SeededVariant(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getBigDecimal(4),
                rs.getString(5)),
        sku);
  }

  /** {@code subTotal}, {@code tax} (21 % {@code HALF_UP}) and {@code total} of priced units. */
  static BigDecimal[] amounts(BigDecimal subTotal) {
    BigDecimal tax = subTotal.multiply(new BigDecimal("0.21")).setScale(2, RoundingMode.HALF_UP);
    return new BigDecimal[] {subTotal, tax, subTotal.add(tax)};
  }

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

  public static void seedLine(
      JdbcTemplate jdbc, UUID session, String sku, int quantity, Instant addedAt) {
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
