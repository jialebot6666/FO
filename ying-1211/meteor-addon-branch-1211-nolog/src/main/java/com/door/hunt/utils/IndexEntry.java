package com.door.hunt.utils;

/**
 * 索引+值对 (从 SlimefunHelper-1.21.1 collections.IndexEntry 移植)。
 */
public record IndexEntry<T>(int index, T val) {}
