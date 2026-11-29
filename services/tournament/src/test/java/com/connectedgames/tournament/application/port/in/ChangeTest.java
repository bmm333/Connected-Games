package com.connectedgames.tournament.application.port.in;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class ChangeTest {

    @Test
    void keepLeavesTheCurrentValue() {
        assertThat(Change.keep().applyTo("old")).isEqualTo("old");
    }

    @Test
    void keepLeavesAMissingValueMissing() {
        assertThat(Change.keep().applyTo(null)).isNull();
    }

    @Test
    void toReplacesTheValue() {
        assertThat(Change.to("new").applyTo("old")).isEqualTo("new");
    }

    @Test
    void toFillsAMissingValue() {
        assertThat(Change.to("new").applyTo(null)).isEqualTo("new");
    }

    @Test
    void clearRemovesTheValue() {
        assertThat(Change.clear().applyTo("old")).isNull();
    }

    @Test
    void toNeedsAValue() {
        assertThatNullPointerException().isThrownBy(() -> Change.to(null)).withMessage("value");
    }

    @Test
    void theFactoriesGiveTheMatchingKind() {
        assertThat(Change.keep()).isInstanceOf(Change.Keep.class);
        assertThat(Change.to(1)).isInstanceOf(Change.To.class);
        assertThat(Change.clear()).isInstanceOf(Change.Clear.class);
    }
}
