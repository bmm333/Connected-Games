package com.connectedgames.catalog.adapters.in.web;

import com.connectedgames.catalog.application.ConflictException;
import com.connectedgames.catalog.application.ForbiddenException;
import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.NotFoundException;
import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.ManageTablesUseCase;
import com.connectedgames.catalog.application.port.in.TableChanges;
import com.connectedgames.catalog.application.port.out.MatchUnavailableException;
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

@WebMvcTest(ManageTablesController.class)
@Import(SecurityConfiguration.class)
class ManageTablesUpdateControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final String PATH = "/tables/{tableId}";
    private static final UUID VENUE = UUID.randomUUID();
    private static final TableId ID = new TableId(UUID.randomUUID());
    private static final Table TABLE = new Table(ID, new VenueId(VENUE), "Calciobalilla verde - Tavolo 1",
            new QrCode("belvedere-t1"), new GameTypeId(UUID.randomUUID()), TableStatus.MAINTENANCE);
    private static final String MAINTENANCE = """
            {"status":"MAINTENANCE"}""";

    @Autowired MockMvc mvc;
    @MockitoBean ManageTablesUseCase manageTables;

    private static RequestPostProcessor manager() {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("roles", List.of(Map.of(
                "role", "VENUE_MANAGER", "venueId", VENUE.toString(), "organizationId", UUID.randomUUID().toString()))));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, RequestPostProcessor token)
            throws Exception {
        if (token != null) {
            request.with(token);
        }
        return mvc.perform(request).andReturn().getResponse();
    }

    private static MockHttpServletRequestBuilder patchWith(String body) {
        return patch(PATH, ID.value()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static void followsTheContract(String method, MockHttpServletResponse response) throws Exception {
        assertThat(CONTRACT.validateResponse(method, PATH, response.getStatus(), response.getContentAsString()))
                .isEmpty();
    }

    @Test
    void theManagerChangesATable() throws Exception {
        TableChanges expected = new TableChanges(Optional.empty(), Optional.empty(), Optional.of(TableStatus.MAINTENANCE));
        when(manageTables.update(any(), eq(ID), eq(expected))).thenReturn(TABLE);

        MockHttpServletResponse response = send(patchWith(MAINTENANCE), manager());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"status\":\"MAINTENANCE\"");
        followsTheContract("patch", response);
        ArgumentCaptor<Caller> caller = ArgumentCaptor.forClass(Caller.class);
        verify(manageTables).update(caller.capture(), eq(ID), eq(expected));
        assertThat(caller.getValue().managedVenues()).containsExactly(new VenueId(VENUE));
    }

    @Test
    void everyFieldOfTheBodyReachesTheUseCase() throws Exception {
        UUID gameType = UUID.randomUUID();
        TableChanges expected = new TableChanges(Optional.of("Vetrina"), Optional.of(new GameTypeId(gameType)),
                Optional.of(TableStatus.OFFLINE));
        when(manageTables.update(any(), eq(ID), eq(expected))).thenReturn(TABLE);

        MockHttpServletResponse response = send(patchWith("""
                {"name":"Vetrina","gameTypeId":"%s","status":"OFFLINE"}""".formatted(gameType)), manager());

        assertThat(response.getStatus()).isEqualTo(200);
        verify(manageTables).update(any(), eq(ID), eq(expected));
    }

    @Test
    void theManagerDeletesATable() throws Exception {
        MockHttpServletResponse response = send(delete(PATH, ID.value()), manager());

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(CONTRACT.declares("delete", PATH, 204)).isTrue();
        verify(manageTables).delete(any(), eq(ID));
    }

    @Test
    void withoutATokenNothingChanges() throws Exception {
        MockHttpServletResponse patched = send(patchWith(MAINTENANCE), null);
        MockHttpServletResponse deleted = send(delete(PATH, ID.value()), null);

        assertThat(patched.getStatus()).isEqualTo(401);
        assertThat(deleted.getStatus()).isEqualTo(401);
        followsTheContract("patch", patched);
        followsTheContract("delete", deleted);
        verifyNoInteractions(manageTables);
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(new ForbiddenException("Only a manager of the venue can do this"), 403),
                Arguments.of(new NotFoundException("Table does not exist"), 404),
                Arguments.of(new ConflictException("A table in use cannot be deleted"), 409),
                Arguments.of(new MatchUnavailableException("The match service does not answer", null), 503));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void refusalsAreProblemsOfTheContract(RuntimeException refusal, int status) throws Exception {
        when(manageTables.update(any(), any(), any())).thenThrow(refusal);
        doThrow(refusal).when(manageTables).delete(any(), any());

        MockHttpServletResponse patched = send(patchWith(MAINTENANCE), manager());
        MockHttpServletResponse deleted = send(delete(PATH, ID.value()), manager());

        assertThat(patched.getStatus()).isEqualTo(status);
        assertThat(deleted.getStatus()).isEqualTo(status);
        assertThat(patched.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(deleted.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        followsTheContract("patch", patched);
        followsTheContract("delete", deleted);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "{\"status\":\"BROKEN\"}", "{\"name\":null,\"status\":\"FREE\"}",
            "{\"gameTypeId\":\"not-a-uuid\"}", "{\"name\":5}", "{\"code\":\"belvedere-t9\"}"})
    void aBodyThatIsNotAValidChangeNeverReachesTheUseCase(String body) throws Exception {
        MockHttpServletResponse response = send(patchWith(body), manager());

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        followsTheContract("patch", response);
        verifyNoInteractions(manageTables);
    }

    @Test
    void aChangeTheUseCaseRefusesIsABadRequest() throws Exception {
        when(manageTables.update(any(), any(), any()))
                .thenThrow(new InvalidRequestException("A table becomes OCCUPIED only through a match"));

        MockHttpServletResponse response = send(patchWith("""
                {"status":"OCCUPIED"}"""), manager());

        assertThat(response.getStatus()).isEqualTo(400);
        followsTheContract("patch", response);
    }
}
