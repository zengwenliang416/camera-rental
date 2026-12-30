package cn.iocoder.yudao.module.rental.service;

import cn.hutool.extra.spring.SpringUtil;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiApiKeyDO;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.enums.model.AiPlatformEnum;
import cn.iocoder.yudao.module.ai.framework.ai.core.model.AiModelFactoryImpl;
import cn.iocoder.yudao.module.ai.service.model.AiApiKeyService;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import cn.iocoder.yudao.module.ai.util.AiUtils;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.context.support.GenericApplicationContext;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SellerRemarkAiOutageHttpTest {

    private static final LocalDate ORDER_DATE = LocalDate.of(2026, 12, 20);
    private static final String FAKE_REMARK = "编的备注：下周看情况再发";
    private static final String FAKE_API_KEY = "fake-api-key";
    private static final Duration SHORT_CALL_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration TIMEOUT_MARGIN = Duration.ofSeconds(2);
    private static final String ACCEPTED = """
            {"sourceMode":"LOGISTICS_DERIVED","shipDate":"2026-12-21","receiveDate":"2026-12-22",
             "returnDate":"2026-12-25","billableStartDate":null,"billableEndDate":null,
             "confidence":0.995,"ambiguous":false,
             "evidenceFields":["shipDate","receiveDate","returnDate"]}""";

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final MockWebServer server = new MockWebServer();
    private final AiModelDO model = AiModelDO.builder()
            .id(1L).keyId(2L).model("fake-chat-model").platform(AiPlatformEnum.OPENAI.getPlatform())
            .temperature(0.0).maxTokens(512).build();
    private final AiModelService aiModelService = mock(AiModelService.class);
    private final AiApiKeyService apiKeyService = mock(AiApiKeyService.class);

    @BeforeAll
    static void provideToolCallingManagerToTheAiModule() {
        GenericApplicationContext context = new GenericApplicationContext();
        context.registerBean(ToolCallingManager.class, () -> ToolCallingManager.builder().build());
        context.refresh();
        SpringUtil springUtil = new SpringUtil();
        springUtil.postProcessBeanFactory(context.getBeanFactory());
        springUtil.setApplicationContext(context);
    }

    @BeforeEach
    void startServer() throws IOException {
        server.start();
        givenOpenAiKeyAt(baseUrl());
    }

    @AfterEach
    void stopServer() throws IOException {
        server.shutdown();
    }

    @Test
    void platformAnsweringBadGatewayIsAskedOnceAndReportedFailedWithinSeconds() {
        server.setDispatcher(always(new MockResponse().setResponseCode(502)));
        when(aiModelService.getChatModel(model.getId())).thenReturn(sharedOpenAiModel());
        SellerRemarkAiFallbackService service = new SellerRemarkAiFallbackService(aiModelService,
                new SellerRemarkChatModels(aiModelService, apiKeyService), objectMapper, Clock.systemUTC());

        SellerRemarkAiAnswer answer = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> service.ask(FAKE_REMARK, ORDER_DATE, model));

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(1, server.getRequestCount());
    }

    @ParameterizedTest
    @ValueSource(ints = {502, 429, 522})
    void overloadedOrFailingPlatformIsAskedOnceAndPausesAsking(int status) {
        server.setDispatcher(always(new MockResponse().setResponseCode(status)));
        SellerRemarkAiFallbackService service = shortTimeoutService();

        SellerRemarkAiAnswer answer = service.ask(FAKE_REMARK, ORDER_DATE, model);

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(1, server.getRequestCount());
        assertTrue(service.isPaused());
    }

    @Test
    void rejectedApiKeyFailsWithoutPausing() {
        server.setDispatcher(always(new MockResponse().setResponseCode(401)));
        SellerRemarkAiFallbackService service = shortTimeoutService();

        SellerRemarkAiAnswer answer = service.ask(FAKE_REMARK, ORDER_DATE, model);

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(1, server.getRequestCount());
        assertFalse(service.isPaused());
    }

    @Test
    void refusedConnectionFailsAndPausesAsking() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        givenOpenAiKeyAt("http://127.0.0.1:" + closedPort);
        SellerRemarkAiFallbackService service = shortTimeoutService();

        SellerRemarkAiAnswer answer = service.ask(FAKE_REMARK, ORDER_DATE, model);

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertTrue(service.isPaused());
    }

    @Test
    void okStatusWithAnHtmlPageInsteadOfAnApiAnswerCountsAsAnOutage() {
        server.setDispatcher(always(new MockResponse().setHeader("Content-Type", "text/html")
                .setBody("<html><body>upstream error</body></html>")));
        SellerRemarkAiFallbackService service = shortTimeoutService();

        SellerRemarkAiAnswer answer = service.ask(FAKE_REMARK, ORDER_DATE, model);

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(1, server.getRequestCount());
        assertTrue(service.isPaused());
    }

    @Test
    void okStatusWithAnApiAnswerCutOffHalfwayCountsAsAnOutage() throws JsonProcessingException {
        String fullAnswer = completion(ACCEPTED);
        server.setDispatcher(always(answer(fullAnswer.substring(0, fullAnswer.length() / 2))));
        SellerRemarkAiFallbackService service = shortTimeoutService();

        SellerRemarkAiAnswer answer = service.ask(FAKE_REMARK, ORDER_DATE, model);

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(1, server.getRequestCount());
        assertTrue(service.isPaused());
    }

    @Test
    void wellFormedApiAnswerWhoseModelContentIsUnreadableFailsWithoutPausing() throws JsonProcessingException {
        server.setDispatcher(always(answer(completion("sorry, I cannot produce JSON right now"))));
        SellerRemarkAiFallbackService service = shortTimeoutService();

        SellerRemarkAiAnswer answer = service.ask(FAKE_REMARK, ORDER_DATE, model);

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(1, server.getRequestCount());
        assertFalse(service.isPaused());
    }

    @Test
    void silentPlatformIsGivenUpAtTheCallTimeoutAndPausesAsking() throws JsonProcessingException {
        SellerRemarkAiFallbackService service = warmedUpShortTimeoutService();
        server.setDispatcher(always(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)));

        SellerRemarkAiAnswer answer = assertTimeoutPreemptively(SHORT_CALL_TIMEOUT.plus(TIMEOUT_MARGIN),
                () -> service.ask(FAKE_REMARK, ORDER_DATE, model));

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(2, server.getRequestCount());
        assertTrue(service.isPaused());
    }

    @Test
    void platformTricklingAValidAnswerIsGivenUpAtTheCallTimeoutAndPausesAsking() throws JsonProcessingException {
        String paddedAnswer = completion(ACCEPTED) + " ".repeat(300);
        SellerRemarkAiFallbackService service = warmedUpShortTimeoutService();
        server.setDispatcher(always(answer(paddedAnswer).throttleBody(1, 200, TimeUnit.MILLISECONDS)));

        SellerRemarkAiAnswer answer = assertTimeoutPreemptively(SHORT_CALL_TIMEOUT.plus(TIMEOUT_MARGIN),
                () -> service.ask(FAKE_REMARK, ORDER_DATE, model));

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(2, server.getRequestCount());
        assertTrue(service.isPaused());
    }

    @Test
    void answerArrivingWithinTheCallTimeoutIsReadAndEndsThePause() throws JsonProcessingException {
        server.enqueue(new MockResponse().setResponseCode(502));
        server.enqueue(answer(completion(ACCEPTED)).setHeadersDelay(300, TimeUnit.MILLISECONDS));
        SellerRemarkAiFallbackService service = shortTimeoutService();
        service.ask(FAKE_REMARK, ORDER_DATE, model);
        assertTrue(service.isPaused());

        SellerRemarkAiAnswer answer = service.ask(FAKE_REMARK, ORDER_DATE, model);

        assertEquals(SellerRemarkAiAnswer.Outcome.ACCEPTED, answer.outcome());
        assertEquals(LocalDate.of(2026, 12, 23), answer.resolution().period().billableStartDate());
        assertFalse(service.isPaused());
    }

    @Test
    void aiModuleSharedModelStillRetriesBadGateway() throws InterruptedException {
        server.setDispatcher(always(new MockResponse().setResponseCode(502)));
        ChatModel sharedModel = sharedOpenAiModel();
        Thread caller = new Thread(() -> sharedModel.call(prompt()));
        caller.setDaemon(true);
        caller.start();

        try {
            assertNotNull(server.takeRequest(2, TimeUnit.SECONDS));
            assertNotNull(server.takeRequest(4, TimeUnit.SECONDS));
        } finally {
            caller.interrupt();
            caller.join(TimeUnit.SECONDS.toMillis(5));
        }
    }

    @Test
    void remarkModelSendsPlainHttp11WithoutOfferingAnUpgrade() throws Exception {
        server.enqueue(answer(completion(ACCEPTED)));

        new SellerRemarkChatModels(aiModelService, apiKeyService, SHORT_CALL_TIMEOUT).forModel(model).call(prompt());

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertNotNull(request);
        assertTrue(request.getRequestLine().endsWith(" HTTP/1.1"), request.getRequestLine());
        assertNull(request.getHeader("Upgrade"));
        assertNull(request.getHeader("HTTP2-Settings"));
    }

    @Test
    void sharedAndRemarkModelsSendTheSameRequestForTheSamePrompt() throws Exception {
        server.enqueue(answer(completion(ACCEPTED)));
        server.enqueue(answer(completion(ACCEPTED)));
        ChatModel remarkModel = new SellerRemarkChatModels(aiModelService, apiKeyService, SHORT_CALL_TIMEOUT)
                .forModel(model);

        sharedOpenAiModel().call(prompt());
        remarkModel.call(prompt());

        RecordedRequest viaShared = server.takeRequest(1, TimeUnit.SECONDS);
        RecordedRequest viaRemark = server.takeRequest(1, TimeUnit.SECONDS);
        assertNotNull(viaShared);
        assertNotNull(viaRemark);
        assertEquals(viaShared.getPath(), viaRemark.getPath());
        assertEquals(objectMapper.readTree(viaShared.getBody().readUtf8()),
                objectMapper.readTree(viaRemark.getBody().readUtf8()));
    }

    private SellerRemarkAiFallbackService warmedUpShortTimeoutService() throws JsonProcessingException {
        SellerRemarkAiFallbackService service = shortTimeoutService();
        server.enqueue(answer(completion(ACCEPTED)));
        assertEquals(SellerRemarkAiAnswer.Outcome.ACCEPTED, service.ask(FAKE_REMARK, ORDER_DATE, model).outcome());
        return service;
    }

    private SellerRemarkAiFallbackService shortTimeoutService() {
        return new SellerRemarkAiFallbackService(aiModelService,
                new SellerRemarkChatModels(aiModelService, apiKeyService, SHORT_CALL_TIMEOUT),
                objectMapper, Clock.systemUTC());
    }

    private void givenOpenAiKeyAt(String url) {
        when(apiKeyService.validateApiKey(model.getKeyId())).thenReturn(AiApiKeyDO.builder()
                .id(model.getKeyId()).platform(AiPlatformEnum.OPENAI.getPlatform())
                .apiKey(FAKE_API_KEY).url(url).build());
    }

    private ChatModel sharedOpenAiModel() {
        return new AiModelFactoryImpl().getOrCreateChatModel(AiPlatformEnum.OPENAI, FAKE_API_KEY, baseUrl());
    }

    private Prompt prompt() {
        return new Prompt(List.of(new SystemMessage("fake system prompt"), new UserMessage(FAKE_REMARK)),
                AiUtils.buildChatOptions(AiPlatformEnum.OPENAI, model.getModel(),
                        model.getTemperature(), model.getMaxTokens()));
    }

    private String baseUrl() {
        return "http://" + server.getHostName() + ":" + server.getPort();
    }

    private String completion(String content) throws JsonProcessingException {
        return objectMapper.writeValueAsString(Map.of(
                "id", "fake-completion", "object", "chat.completion", "created", 1,
                "model", model.getModel(),
                "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                        "message", Map.of("role", "assistant", "content", content))),
                "usage", Map.of("prompt_tokens", 1, "completion_tokens", 1, "total_tokens", 2)));
    }

    private static MockResponse answer(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }

    private static Dispatcher always(MockResponse response) {
        return new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return response;
            }
        };
    }

}
