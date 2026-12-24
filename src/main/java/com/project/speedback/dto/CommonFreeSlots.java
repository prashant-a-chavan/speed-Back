package com.project.speedback.dto;

import java.util.List;

public record CommonFreeSlots(List<Integer> slotNumbers, int durationMinutes) {}
