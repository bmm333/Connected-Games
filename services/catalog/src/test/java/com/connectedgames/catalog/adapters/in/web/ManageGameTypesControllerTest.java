package com.connectedgames.catalog.adapters.in.web;

import com.connectedgames.catalog.application.ConflictException;
import com.connectedgames.catalog.application.ForbiddenException;
import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.NotFoundException;
import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.GameTypeChanges;
import com.connectedgames.catalog.application.port.in.ManageGameTypesUseCase;
import com.connectedgames.catalog.application.port.in.NewGameType;
import com.connectedgames.catalog.domain.gametype.GameMode;
import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorKind;
import com.connectedgames.catalog.domain.gametype.SensorSignal;
import com.connectedgames.catalog.domain.gametype.Side;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

@WebMvcTest(ManageGameTypesController.class)
@Import(SecurityConfiguration.class)
class ManageGameTypesControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final String ALL = "/game-types";
    private static final String ONE = "/game-types/{gameTypeId}";
    private static final String SENSORS = "/game-types/{gameTypeId}/sensors";
    private static final GameTypeId ID = new GameTypeId(UUID.randomUUID());
    private static final GameType FOOSBALL = new GameType(ID, "Calciobalilla", GameMode.TEAM, 2, 10);
    private static final String NEW = """
            {"name":"Calciobalilla","mode":"TEAM","participantsPerSide":2,"pointsToWin":10}""";
    private static final String SENSOR_LIST = """
            {"sensors":[{"name":"Gol rosso","kind":"IR","signal":"SCORE","side":"RED"},
                        {"name":"Avvio","kind":"EMULATED","signal":"START"}]}""";
    private static final Sensor RED = new Sensor("Gol rosso", SensorKind.IR, SensorSignal.SCORE, Side.RED);
    private static final Sensor START = new Sensor("Avvio", SensorKind.EMULATED, SensorSignal.START, null);

    @Autowired MockMvc mvc;
    @MockitoBean ManageGameTypesUseCase manageGameTypes;

    private static RequestPostProcessor gameAdmin() {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("roles", List.of(Map.of("role", "GAME_ADMIN"))));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, RequestPostProcessor token)
            throws Exception {
        if (token != null) {
            request.with(token);
        }
        return mvc.perform(request).andReturn().getResponse();
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static void followsTheContract(String method, String path, MockHttpServletResponse response)
            throws Exception {
        assertThat(CONTRACT.validateResponse(method, path, response.getStatus(), response.getContentAsString()))
                .isEmpty();
    }

    @Test
    void theGameAdminCreatesAGameType() throws Exception {
        NewGameType expected = new NewGameType("Calciobalilla", GameMode.TEAM, 2, 10);
        when(manageGameTypes.create(any(), eq(expected))).thenReturn(FOOSBALL);

        MockHttpServletResponse response = send(json(post(ALL), NEW), gameAdmin());

        assertThat(response.getStatus()).isEqualTo(201);
        followsTheContract("post", ALL, response);
        ArgumentCaptor<Caller> caller = ArgumentCaptor.forClass(Caller.class);
        verify(manageGameTypes).create(caller.capture(), eq(expected));
        assertThat(caller.getValue().gameAdmin()).isTrue();
    }

    @Test
    void theGameAdminChangesTheNameAndThePointsToWin() throws Exception {
        GameTypeChanges expected = new GameTypeChanges(Optional.of("Biliardino"), Optional.of(7));
        when(manageGameTypes.update(any(), eq(ID), eq(expected))).thenReturn(FOOSBALL);

        MockHttpServletResponse response = send(json(patch(ONE, ID.value()), """
                {"name":"Biliardino","pointsToWin":7}"""), gameAdmin());

        assertThat(response.getStatus()).isEqualTo(200);
        followsTheContract("patch", ONE, response);
    }

    @Test
    void theGameAdminDeletesAGameType() throws Exception {
        MockHttpServletResponse response = send(delete(ONE, ID.value()), gameAdmin());

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(CONTRACT.declares("delete", ONE, 204)).isTrue();
        verify(manageGameTypes).delete(any(), eq(ID));
    }

    @Test
    void theGameAdminSetsTheSensorsAndASensorWithoutSideHasNoSideField() throws Exception {
        when(manageGameTypes.replaceSensors(any(), eq(ID), eq(List.of(RED, START)))).thenReturn(List.of(RED, START));

        MockHttpServletResponse response = send(json(put(SENSORS, ID.value()), SENSOR_LIST), gameAdmin());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"side\":\"RED\"").doesNotContain("null");
        followsTheContract("put", SENSORS, response);
    }

    @Test
    void withoutATokenNothingIsWritten() throws Exception {
        assertThat(send(json(post(ALL), NEW), null).getStatus()).isEqualTo(401);
        assertThat(send(json(patch(ONE, ID.value()), "{\"pointsToWin\":7}"), null).getStatus()).isEqualTo(401);
        assertThat(send(delete(ONE, ID.value()), null).getStatus()).isEqualTo(401);
        assertThat(send(json(put(SENSORS, ID.value()), SENSOR_LIST), null).getStatus()).isEqualTo(401);
        verifyNoInteractions(manageGameTypes);
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(new ForbiddenException("Only a game admin can do this"), 403),
                Arguments.of(new NotFoundException("Game type does not exist"), 404),
                Arguments.of(new ConflictException("Tables use this game type"), 409),
                Arguments.of(new InvalidRequestException("Points to win cannot be less than 1"), 400));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void refusalsAreProblemsOfTheContract(RuntimeException refusal, int status) throws Exception {
        when(manageGameTypes.create(any(), any())).thenThrow(refusal);
        when(manageGameTypes.update(any(), any(), any())).thenThrow(refusal);
        when(manageGameTypes.replaceSensors(any(), any(), any())).thenThrow(refusal);
        doThrow(refusal).when(manageGameTypes).delete(any(), any());

        expectRefusal("post", ALL, send(json(post(ALL), NEW), gameAdmin()), status);
        expectRefusal("patch", ONE, send(json(patch(ONE, ID.value()), "{\"pointsToWin\":7}"), gameAdmin()), status);
        expectRefusal("delete", ONE, send(delete(ONE, ID.value()), gameAdmin()), status);
        expectRefusal("put", SENSORS, send(json(put(SENSORS, ID.value()), SENSOR_LIST), gameAdmin()), status);
    }

    private static void expectRefusal(String method, String path, MockHttpServletResponse response, int status)
            throws Exception {
        if (!CONTRACT.declares(method, path, status)) {
            return;
        }
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        followsTheContract(method, path, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "{\"pointsToWin\":null}", "{\"pointsToWin\":\"7\"}", "{\"pointsToWin\":1.5}",
            "{\"mode\":\"INDIVIDUAL\"}", "{\"participantsPerSide\":3}", "{\"name\":3}", "{\"color\":\"red\"}"})
    void aChangeThatIsNotValidNeverReachesTheUseCase(String body) throws Exception {
        MockHttpServletResponse response = send(json(patch(ONE, ID.value()), body), gameAdmin());

        assertThat(response.getStatus()).isEqualTo(400);
        followsTheContract("patch", ONE, response);
        verifyNoInteractions(manageGameTypes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"name\":\"X\",\"mode\":\"TEAM\",\"pointsToWin\":10}", "not json",
            "{\"name\":\"X\",\"mode\":\"TEAM\",\"participantsPerSide\":\"2\",\"pointsToWin\":10}",
            "{\"name\":\"X\",\"mode\":\"TEAM\",\"participantsPerSide\":2.7,\"pointsToWin\":10}",
            "{\"name\":\"X\",\"mode\":1,\"participantsPerSide\":2,\"pointsToWin\":10}",
            "{\"name\":3,\"mode\":\"TEAM\",\"participantsPerSide\":2,\"pointsToWin\":10}"})
    void aNewGameTypeWithoutItsRulesNeverReachesTheUseCase(String body) throws Exception {
        MockHttpServletResponse response = send(json(post(ALL), body), gameAdmin());

        assertThat(response.getStatus()).isEqualTo(400);
        followsTheContract("post", ALL, response);
        verifyNoInteractions(manageGameTypes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"sensors\":[null]}", "{\"sensors\":[{\"name\":\"Gol\",\"kind\":\"IR\"}]}",
            "{\"sensors\":[{\"name\":\"Gol\",\"kind\":\"IR\",\"signal\":\"SCORE\"}]}",
            "{\"sensors\":[{\"name\":\"Gol\",\"kind\":\"LASER\",\"signal\":\"SCORE\",\"side\":\"RED\"}]}",
            "{\"sensors\":[{\"name\":\"Gol\",\"kind\":0,\"signal\":0,\"side\":1}]}",
            "{\"sensors\":[{\"name\":3,\"kind\":\"IR\",\"signal\":\"SCORE\",\"side\":\"RED\"}]}",
            "{\"sensors\":{\"name\":\"Gol\"}}"})
    void aSensorListThatIsNotValidNeverReachesTheUseCase(String body) throws Exception {
        MockHttpServletResponse response = send(json(put(SENSORS, ID.value()), body), gameAdmin());

        assertThat(response.getStatus()).isEqualTo(400);
        followsTheContract("put", SENSORS, response);
        verifyNoInteractions(manageGameTypes);
    }
}
