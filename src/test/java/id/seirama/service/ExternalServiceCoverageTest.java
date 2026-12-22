package id.seirama.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.seirama.model.Song;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

@SuppressWarnings("removal")
class ExternalServiceCoverageTest {
    private static final String ID = "abcdefghijk";
    private final ObjectMapper mapper = new ObjectMapper();
    private final List<Song> songs = List.of(
            new Song(1L, "A", "B", "pop", 2000, null, LocalDateTime.now()),
            new Song(2L, "C", "D", "pop", 2001, null, LocalDateTime.now()));

    private RestClient.Builder builder() {
        return RestClient.builder()
                .messageConverters(list -> list.add(0, new MappingJackson2HttpMessageConverter()));
    }

    private GeminiService gemini(String body) {
        RestClient.Builder builder = builder();
        MockRestServiceServer.bindTo(builder).build()
                .expect(manyTimes(), anything())
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        return new GeminiService(builder, mapper, "key", "models/test");
    }

    private GeminiService geminiText(String text) throws JsonProcessingException {
        return gemini(mapper.writeValueAsString(
                Map.of("choices", List.of(Map.of("message", Map.of("content", text))))));
    }

    @Test
    void composesBoundedSoundscape() throws JsonProcessingException {
        String json = "```json\n{\"title\":\"T\",\"bpm\":10,\"waveform\":\"x\",\"chords\":["
                + "{\"frequencies\":[220,1,null,9999]},"
                + "{\"name\":\"n\",\"frequencies\":[330],\"melodyFrequencies\":[440,0]}]}\n```";

        var result = geminiText(json).composeSoundscape("tidur");

        assertEquals(54, result.bpm());
        assertEquals("sine", result.waveform());
    }

    @Test
    void rejectsBrokenSoundscapes() throws JsonProcessingException {
        for (String json : List.of("bukan json", "null", "{}", "{\"title\":\" \"}", "{\"title\":\"T\"}",
                "{\"title\":\"T\",\"chords\":[]}", "{\"title\":\"T\",\"chords\":[{}]}",
                "{\"title\":\"T\",\"chords\":[{\"frequencies\":[]}]}",
                "{\"title\":\"T\",\"chords\":[{\"frequencies\":[1]}]}")) {
            GeminiService service = geminiText(json);
            assertThrows(IllegalStateException.class, () -> service.composeSoundscape("x"));
        }
    }

    @Test
    void rejectsBrokenDraftsAndResponses() throws JsonProcessingException {
        String longText = "a".repeat(1001);
        String track = "{\"title\":\"t\",\"artist\":\"a\"}";
        for (String json : List.of("x", "null", "{}", "{\"name\":\"n\"}", "{\"name\":\"n\",\"tracks\":[]}",
                "{\"name\":\"" + longText + "\",\"tracks\":[" + track + "]}",
                "{\"name\":\"n\",\"description\":\"" + longText + "\",\"tracks\":[" + track + "]}",
                "{\"name\":\"n\",\"tracks\":[{\"artist\":\"a\"}]}",
                "{\"name\":\"n\",\"tracks\":[{\"title\":\"t\"}]}",
                "{\"name\":\"n\",\"tracks\":[{\"title\":\"" + longText + "\",\"artist\":\"a\"}]}")) {
            GeminiService service = geminiText(json);
            assertThrows(IllegalStateException.class, () -> service.generatePlaylistDraft("x", 1, songs));
        }
        for (String body : List.of("{}", "{\"choices\":[]}", "{\"choices\":[1]}",
                "{\"choices\":[{}]}", "{\"choices\":[{\"message\":{}}]}")) {
            GeminiService service = gemini(body);
            assertThrows(IllegalStateException.class, () -> service.answer("theme", "p", songs));
        }
    }

    @Test
    void sanitizesDraftAndAnswers() throws JsonProcessingException {
        String json = "{\"name\":\"n\",\"tracks\":["
                + "{\"source\":\"library\",\"songId\":1,\"title\":\"t\",\"artist\":\"a\",\"releaseYear\":1800},"
                + "{\"source\":\"library\",\"songId\":9,\"title\":\"t\",\"artist\":\"a\",\"releaseYear\":2999,"
                + "\"genre\":\" \",\"reason\":\"r\"}]}";

        var draft = geminiText(json).generatePlaylistDraft("tema", 99, songs);

        assertEquals("library", draft.tracks().get(0).source());
        assertEquals("new", draft.tracks().get(1).source());
        assertEquals("ok", geminiText("ok").answer("recommend", "p", songs));
        assertEquals("ok", geminiText("ok").answer("theme", "p", List.of()));
    }

    @Test
    void failsWithoutKeyOrOnHttpError() {
        var noKey = new GeminiService(builder(), mapper, null, null);
        assertThrows(IllegalStateException.class, () -> noKey.answer("theme", "p", songs));
        assertThrows(IllegalStateException.class, () -> noKey.generatePlaylistDraft("p", 5, songs));

        RestClient.Builder builder = builder();
        MockRestServiceServer.bindTo(builder).build().expect(anything()).andRespond(withServerError());
        var failing = new GeminiService(builder, mapper, "key", "m");
        assertThrows(RuntimeException.class, () -> failing.answer("theme", "p", songs));
    }

    @Test
    void picksBestPreview() {
        RestClient.Builder builder = builder();
        MockRestServiceServer.bindTo(builder).build().expect(anything()).andRespond(withSuccess(
                "{\"results\":[{\"trackName\":\"x\"},{\"previewUrl\":\"u1\",\"trackName\":\"z\"},"
                        + "{\"previewUrl\":\"u2\",\"trackName\":\"Lagu\",\"artistName\":\"Band\"}]}",
                MediaType.APPLICATION_JSON));

        var preview = new AudioLookupService(builder, mapper, "").findPreview("lagu", "band");

        assertEquals("u2", preview.previewUrl());
    }

    @Test
    void reportsMissingPreview() {
        RestClient.Builder builder = builder();
        MockRestServiceServer.bindTo(builder).build().expect(anything())
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertFalse(new AudioLookupService(builder, mapper, "").findPreview("a", "").found());
    }

    private String page() {
        return "<script>var ytInitialData = {\"a\":[{\"videoRenderer\":{\"videoId\":\"" + ID + "\","
                + "\"title\":{\"simpleText\":\"J\"},\"longBylineText\":{\"runs\":[{\"text\":\"K\"}]}}}]};</script>";
    }

    @Test
    void usesDataApiThenFallsBack() {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(anything()).andRespond(withSuccess("{\"items\":[{\"id\":{\"videoId\":\"" + ID
                + "\"}},{\"id\":{}}]}", MediaType.APPLICATION_JSON));
        server.expect(anything()).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        server.expect(anything()).andRespond(withSuccess(page(), MediaType.TEXT_HTML));
        server.expect(anything()).andRespond(withServerError());
        server.expect(anything()).andRespond(withSuccess("<html></html>", MediaType.TEXT_HTML));
        var service = new AudioLookupService(builder, mapper, "key");

        assertEquals(1, service.findVideos("a", "b").videos().size());
        assertEquals(1, service.findVideos("a", "b").videos().size());
        assertNotNull(service.findVideos("a", "b").message());
    }

    @Test
    void reportsUnreadablePage() {
        RestClient.Builder builder = builder();
        MockRestServiceServer.bindTo(builder).build().expect(anything()).andRespond(withSuccess(
                "var ytInitialData = {rusak};</script>", MediaType.TEXT_HTML));

        assertTrue(new AudioLookupService(builder, mapper, null).findVideos("a", "b").videos().isEmpty());
    }
}
