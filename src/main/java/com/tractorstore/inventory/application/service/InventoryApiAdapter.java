package com.tractorstore.inventory.application.service;

import com.tractorstore.inventory.api.InventoryApi;
import com.tractorstore.inventory.application.port.in.DecreaseStockUseCase;
import com.tractorstore.inventory.application.port.in.GetStockUseCase;
import org.springframework.stereotype.Service;

/** Public face of the module: delegates to its use cases, adds no logic. */
@Service
class InventoryApiAdapter implements InventoryApi {

  private final DecreaseStockUseCase decreaseStock;
  private final GetStockUseCase getStock;

  InventoryApiAdapter(DecreaseStockUseCase decreaseStock, GetStockUseCase getStock) {
    this.decreaseStock = decreaseStock;
    this.getStock = getStock;
  }

  @Override
  public boolean decreaseStock(String sku, int quantity) {
    return decreaseStock.decrease(sku, quantity);
  }

  @Override
  public int availableUnits(String sku) {
    return getStock.availableUnits(sku);
  }
}
