package cn.iocoder.yudao.module.rental.service;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiApiKeyDO;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.enums.model.AiPlatformEnum;
import cn.iocoder.yudao.module.ai.service.model.AiApiKeyService;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.openai.api.common.OpenAiApiConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class SellerRemarkChatModels {

    static final Duration CALL_TIMEOUT = Duration.ofSeconds(40);

    private final AiModelService aiModelService;
    private final AiApiKeyService apiKeyService;
    private final Duration callTimeout;
    private final Map<OpenAiEndpoint, ChatModel> openAiModels = new ConcurrentHashMap<>();

    @Autowired
    public SellerRemarkChatModels(AiModelService aiModelService, AiApiKeyService apiKeyService) {
        this(aiModelService, apiKeyService, CALL_TIMEOUT);
    }

    SellerRemarkChatModels(AiModelService aiModelService, AiApiKeyService apiKeyService, Duration callTimeout) {
        this.aiModelService = aiModelService;
        this.apiKeyService = apiKeyService;
        this.callTimeout = callTimeout;
    }

    public ChatModel forModel(AiModelDO model) {
        AiApiKeyDO apiKey = apiKeyService.validateApiKey(model.getKeyId());
        if (AiPlatformEnum.validatePlatform(apiKey.getPlatform()) != AiPlatformEnum.OPENAI) {
            return aiModelService.getChatModel(model.getId());
        }
        return openAiModels.computeIfAbsent(new OpenAiEndpoint(apiKey.getUrl(), apiKey.getApiKey()),
                this::buildOpenAiChatModel);
    }

    private ChatModel buildOpenAiChatModel(OpenAiEndpoint endpoint) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build());
        requestFactory.setReadTimeout(callTimeout);
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl(StrUtil.blankToDefault(endpoint.url(), OpenAiApiConstants.DEFAULT_BASE_URL))
                .apiKey(endpoint.apiKey())
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .responseErrorHandler(new DefaultResponseErrorHandler())
                .build();
        return OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).build())
                .build();
    }

    private record OpenAiEndpoint(String url, String apiKey) {
    }

}
