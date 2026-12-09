package com.traceback.demoshop.shop;

import java.math.BigDecimal;

/** In-memory demo product item. */
public record Product(String id, String name, String category, BigDecimal price, int stock) {}
