package com.connectedgames.tournament.application.port.in;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PageTest {

    private static final List<Integer> ITEMS = List.of(1, 2, 3, 4, 5);

    @Test
    void theLimitStartsFromOne() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Page(0, 0)).withMessage("limit starts from 1");
        assertThat(new Page(1, 0).limit()).isEqualTo(1);
    }

    @Test
    void theOffsetStartsFromZero() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Page(1, -1)).withMessage("offset starts from 0");
        assertThat(new Page(1, 0).offset()).isZero();
    }

    @Test
    void takesTheFirstItems() {
        assertThat(new Page(2, 0).slice(ITEMS)).containsExactly(1, 2);
    }

    @Test
    void skipsTheOffset() {
        assertThat(new Page(2, 2).slice(ITEMS)).containsExactly(3, 4);
    }

    @Test
    void theLastPageCanBeShorter() {
        assertThat(new Page(3, 3).slice(ITEMS)).containsExactly(4, 5);
    }

    @Test
    void aLimitAsBigAsTheListTakesEverything() {
        assertThat(new Page(5, 0).slice(ITEMS)).containsExactlyElementsOf(ITEMS);
    }

    @Test
    void anOffsetAtTheEndIsEmpty() {
        assertThat(new Page(2, 5).slice(ITEMS)).isEmpty();
    }

    @Test
    void anOffsetAfterTheEndIsEmpty() {
        assertThat(new Page(2, 9).slice(ITEMS)).isEmpty();
    }

    @Test
    void aHugeLimitDoesNotOverflow() {
        assertThat(new Page(Integer.MAX_VALUE, 2).slice(ITEMS)).containsExactly(3, 4, 5);
    }

    @Test
    void anEmptyListStaysEmpty() {
        assertThat(new Page(5, 0).slice(List.of())).isEmpty();
    }

    @Test
    void theSliceDoesNotFollowTheOriginalList() {
        List<Integer> items = new ArrayList<>(ITEMS);

        List<Integer> slice = new Page(2, 0).slice(items);
        items.set(0, 99);

        assertThat(slice).containsExactly(1, 2);
    }
}
