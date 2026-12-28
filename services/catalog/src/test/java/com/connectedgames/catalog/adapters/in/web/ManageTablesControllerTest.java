package com.connectedgames.catalog.adapters.in.web;

import com.connectedgames.catalog.application.ConflictException;
import com.connectedgames.catalog.application.ForbiddenException;
import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.NotFoundException;
import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.ManageTablesUseCase;
import com.connectedgames.catalog.application.port.in.NewTable;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.QrCode;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.table.TableStatus;
import com.connectedgames.catalog.domain.venue.VenueId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@WebMvcTest(ManageTablesController.class)
@Import(SecurityConfiguration.class)
class ManageTablesControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final String PATH = "/venues/{venueId}/tables";
    private static final UUID VENUE = UUID.randomUUID();
    private static final UUID FOOSBALL = UUID.randomUUID();
    private static final String BODY = """
            {"name":"Calciobalilla verde - Tavolo 5","gameTypeId":"%s"}""".formatted(FOOSBALL);
    private static final Table TABLE = new Table(new TableId(UUID.randomUUID()), new VenueId(VENUE),
            "Calciobalilla verde - Tavolo 5", new QrCode("k3v9x2m8q1w7"), new GameTypeId(FOOSBALL), TableStatus.FREE);

    @Autowired MockMvc mvc;
    @MockitoBean ManageTablesUseCase manageTables;

    private static RequestPostProcessor managerOf(UUID venue) {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("roles", List.of(Map.of(
                "role", "VENUE_MANAGER", "venueId", venue.toString(), "organizationId", UUID.randomUUID().toString()))));
    }

    private MockHttpServletResponse send(String body, RequestPostProcessor token) throws Exception {
        var request = post(PATH, VENUE).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) {
            request.with(token);
        }
        return mvc.perform(request).andReturn().getResponse();
    }

    private static void followsTheContract(MockHttpServletResponse response) throws Exception {
        assertThat(CONTRACT.validateResponse("post", PATH, response.getStatus(), response.getContentAsString()))
                .isEmpty();
    }

    @Test
    void theManagerOfTheVenueCreatesATable() throws Exception {
        NewTable expected = new NewTable("Calciobalilla verde - Tavolo 5", new GameTypeId(FOOSBALL));
        when(manageTables.create(any(), eq(new VenueId(VENUE)), eq(expected))).thenReturn(TABLE);

        MockHttpServletResponse response = send(BODY, managerOf(VENUE));

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getContentAsString()).contains("\"code\":\"k3v9x2m8q1w7\"", "\"status\":\"FREE\"");
        followsTheContract(response);
        ArgumentCaptor<Caller> caller = ArgumentCaptor.forClass(Caller.class);
        verify(manageTables).create(caller.capture(), eq(new VenueId(VENUE)), eq(expected));
        assertThat(caller.getValue().managedVenues()).containsExactly(new VenueId(VENUE));
    }

    @Test
    void withoutATokenIsUnauthorized() throws Exception {
        MockHttpServletResponse response = send(BODY, null);

        assertThat(response.getStatus()).isEqualTo(401);
        followsTheContract(response);
        verifyNoInteractions(manageTables);
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(new ForbiddenException("Only a manager of the venue can do this"), 403),
                Arguments.of(new NotFoundException("Venue does not exist"), 404),
                Arguments.of(new InvalidRequestException("Game type does not exist"), 400),
                Arguments.of(new ConflictException("The venue already has a table named x"), 409),
                Arguments.of(new DataIntegrityViolationException("duplicate key"), 409));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void refusalsAreProblemsOfTheContract(RuntimeException refusal, int status) throws Exception {
        when(manageTables.create(any(), any(), any())).thenThrow(refusal);

        MockHttpServletResponse response = send(BODY, managerOf(VENUE));

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        followsTheContract(response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"name\":\"Tavolo 5\"}", "{\"name\":5,\"gameTypeId\":\"00000000-0000-4000-8000-000000000001\"}",
            "{\"name\":\"Tavolo 5\",\"gameTypeId\":7}", "[]"})
    void aBodyThatIsNotANewTableIsABadRequest(String body) throws Exception {
        MockHttpServletResponse response = send(body, managerOf(VENUE));

        assertThat(response.getStatus()).isEqualTo(400);
        followsTheContract(response);
        verifyNoInteractions(manageTables);
    }

    @Test
    void aBodyThatIsNotJsonIsABadRequest() throws Exception {
        MockHttpServletResponse response = send("not json", managerOf(VENUE));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        followsTheContract(response);
        verifyNoInteractions(manageTables);
    }
}
