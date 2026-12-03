package com.restaurant.system.order.entity;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurant.system.allo.combo.FixedComboSnapshot;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class FixedComboSnapshotConverter implements AttributeConverter<FixedComboSnapshot, String> {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String convertToDatabaseColumn(FixedComboSnapshot value) {
        if (value == null) return null;
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to store fixed combo snapshot", e);
        }
    }

    @Override
    public FixedComboSnapshot convertToEntityAttribute(String value) {
        if (value == null) return null;
        try {
            return JSON.readValue(value, FixedComboSnapshot.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to read fixed combo snapshot", e);
        }
    }
}
