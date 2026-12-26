package cn.iocoder.yudao.module.rental.service;

import cn.hutool.extra.spring.SpringUtil;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.enums.model.AiPlatformEnum;
import cn.iocoder.yudao.module.ai.framework.ai.core.model.AiModelFactoryImpl;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.context.support.GenericApplicationContext;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SellerRemarkAiOutageHttpTest {

    private static final LocalDate ORDER_DATE = LocalDate.of(2026, 12, 20);
    private static final String FAKE_REMARK = "编的备注：下周看情况再发";
    private static final String FAKE_API_KEY = "fake-api-key";

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final MockWebServer server = new MockWebServer();
    private final AiModelDO model = AiModelDO.builder()
            .id(1L).keyId(2L).model("fake-chat-model").platform(AiPlatformEnum.OPENAI.getPlatform())
            .temperature(0.0).maxTokens(512).build();

    @BeforeAll
    static void provideToolCallingManagerToTheAiModule() {
        GenericApplicationContext context = new GenericApplicationContext();
        context.registerBean(ToolCallingManager.class, () -> ToolCallingManager.builder().build());
        context.refresh();
        SpringUtil springUtil = new SpringUtil();
        springUtil.postProcessBeanFactory(context.getBeanFactory());
        springUtil.setApplicationContext(context);
    }

    @AfterEach
    void stopServer() throws IOException {
        server.shutdown();
    }

    @Test
    void platformAnsweringBadGatewayIsAskedOnceAndReportedFailedWithinSeconds() throws IOException {
        server.setDispatcher(always(new MockResponse().setResponseCode(502)));
        server.start();
        AiModelService aiModelService = mock(AiModelService.class);
        when(aiModelService.getChatModel(model.getId())).thenReturn(sharedOpenAiModel());
        SellerRemarkAiFallbackService service = new SellerRemarkAiFallbackService(aiModelService, objectMapper);

        SellerRemarkAiAnswer answer = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> service.ask(FAKE_REMARK, ORDER_DATE, model));

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        assertEquals(1, server.getRequestCount());
    }

    private ChatModel sharedOpenAiModel() {
        return new AiModelFactoryImpl().getOrCreateChatModel(AiPlatformEnum.OPENAI, FAKE_API_KEY, baseUrl());
    }

    private String baseUrl() {
        return "http://" + server.getHostName() + ":" + server.getPort();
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
