package com.connectedgames.catalog.domain.gametype;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SensorTest {

    private static Sensor score(String name, Side side) {
        return new Sensor(name, SensorKind.IR, SensorSignal.SCORE, side);
    }

    @Test
    void aScoreSensorGivesThePointToASide() {
        assertThat(score(" Gol rosso ", Side.RED).name()).isEqualTo("Gol rosso");
        assertThatIllegalArgumentException().isThrownBy(() -> score("Gol rosso", null));
    }

    @Test
    void onlyAScoreSensorHasASide() {
        assertThat(new Sensor("Avvio", SensorKind.EMULATED, SensorSignal.START, null).side()).isNull();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Sensor("Fine", SensorKind.CAMERA, SensorSignal.END, Side.BLUE));
    }

    @Test
    void theNameIsShortAndPrintable() {
        assertThatIllegalArgumentException().isThrownBy(() -> score(" ", Side.RED));
        assertThatIllegalArgumentException().isThrownBy(() -> score("x".repeat(41), Side.RED));
        assertThatIllegalArgumentException().isThrownBy(() -> score("Gol\nrosso", Side.RED));
    }

    @Test
    void twoSensorsOfAListCannotShareANameIgnoringCase() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new SensorList(List.of(score("Gol rosso", Side.RED), score("GOL ROSSO", Side.BLUE))));
    }

    @Test
    void aListHasAtMostSixteenSensors() {
        List<Sensor> sixteen = IntStream.range(0, 16).mapToObj(i -> score("Sensore " + i, Side.RED)).toList();
        List<Sensor> seventeen = IntStream.range(0, 17).mapToObj(i -> score("Sensore " + i, Side.RED)).toList();

        assertThat(new SensorList(sixteen).sensors()).hasSize(16);
        assertThat(new SensorList(List.of()).sensors()).isEmpty();
        assertThatIllegalArgumentException().isThrownBy(() -> new SensorList(seventeen));
    }
}
