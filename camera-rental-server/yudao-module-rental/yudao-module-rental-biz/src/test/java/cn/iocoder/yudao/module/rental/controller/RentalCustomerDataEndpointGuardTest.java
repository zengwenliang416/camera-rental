package cn.iocoder.yudao.module.rental.controller;

import cn.iocoder.yudao.module.rental.config.RentalCustomerDataWebConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.ServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fails when a rental endpoint's request carries a field whose name looks like customer data but the endpoint is
 * neither in {@code RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS} nor explained in {@code NOT_CUSTOMER_DATA}.
 * It judges by field names only. Known blind spots: the fields of a generic wrapper type itself are not read, only
 * its type arguments (a {@code @RequestBody Envelope<Order>} is checked through {@code Order}); and an entry in
 * {@code NOT_CUSTOMER_DATA} exempts the whole endpoint, so a customer field added later to an exempted endpoint is
 * not reported.
 */
class RentalCustomerDataEndpointGuardTest {

    private static final String CONTROLLERS = "cn.iocoder.yudao.module.rental.controller";
    private static final String FIXTURE_CONTROLLERS = "cn.iocoder.yudao.module.rental.logguardfixture.controller";

    private static final List<String> CUSTOMER_DATA_WORDS = List.of("mobile", "phone", "address", "wechat", "weixin",
            "receiver", "sender", "contact", "customer", "consignee", "buyer", "nick", "keyword", "text", "remark",
            "description", "note", "reason", "idcard", "body");

    private static final String STAFF_NOTE = "是员工自己写的操作说明，不是客户填写的资料，排查要用";
    private static final String XIANYU_PUSH = "body 是闲管家推送，只有订单号或商品编号、状态、店铺账号（seller_id、user_name），"
            + "收件人资料靠订单详情补拉、推送里没有；路径不在 /admin-api、/app-api 下，访问日志不记";

    private static final Map<String, String> NOT_CUSTOMER_DATA = Map.ofEntries(
            entry("GET /admin-api/rental/configuration/product-rule/page", "keyword 只搜闲鱼商品编号和商品标题"),
            entry("GET /admin-api/rental/device/page", "keyword 只搜设备编号和序列号"),
            entry("GET /admin-api/rental/return-registration/page", "keyword 只搜登记单号、闲鱼订单号和运单号"),
            entry("GET /admin-api/rental/schedule/workbench", "keyword 只搜设备编号、旧编号、序列号和型号"),
            entry("GET /admin-api/rental/staff/carry-concerts/detail", "name 是演出名"),
            entry("POST /admin-api/rental/staff/carry-trips/{tripId}/concert", "concertName 是演出名"),
            entry("POST /admin-api/rental/configuration/catalog/category/create", "categoryName 是设备分类名"),
            entry("PUT /admin-api/rental/configuration/catalog/category/update", "categoryName 是设备分类名"),
            entry("POST /admin-api/rental/device/catalog/category/create", "categoryName 是设备分类名"),
            entry("POST /admin-api/rental/configuration/catalog/model/create", "modelName 是设备型号名"),
            entry("PUT /admin-api/rental/configuration/catalog/model/update", "modelName 是设备型号名"),
            entry("POST /admin-api/rental/device/catalog/model/create", "modelName 是设备型号名"),
            entry("POST /admin-api/rental/device/import/preview", "fileName 是导入的设备表格的文件名"),
            entry("POST /admin-api/rental/device/labels/download", "shopName、phone 是印在设备标签上的店铺名和店铺电话"),
            entry("POST /admin-api/rental/device/labels/preview", "shopName、phone 是印在设备标签上的店铺名和店铺电话"),
            entry("POST /admin-api/rental/xianyu/order/ship", "expressName 是快递公司名"),
            entry("POST /admin-api/rental/xianyu/order/dispatch-backfill", "expressName 是快递公司名；reason " + STAFF_NOTE),
            entry("PUT /admin-api/rental/logistics/operations/carrier-mapping",
                    "displayName 是快递公司显示名，phoneRequirement 是下单要不要填手机号的配置"),
            entry("PUT /admin-api/rental/logistics/operations/provider-config", "addressParseEnabled 是智能地址解析开关"),
            entry("PUT /admin-api/rental/logistics/operations/provider-credential",
                    "credentialName 是凭据名称，customerCode 是快递100 给店铺的商户编号"),
            entry("POST /admin-api/rental/configuration/product-rule/create", "ruleNote " + STAFF_NOTE),
            entry("PUT /admin-api/rental/configuration/product-rule/update", "ruleNote " + STAFF_NOTE),
            entry("POST /admin-api/rental/device-lock", "reason " + STAFF_NOTE),
            entry("PUT /admin-api/rental/device-lock/{id}/release", "reason " + STAFF_NOTE),
            entry("POST /admin-api/rental/device/inspect", "note " + STAFF_NOTE),
            entry("POST /admin-api/rental/device/receive", "note " + STAFF_NOTE),
            entry("POST /admin-api/rental/device/return", "note " + STAFF_NOTE),
            entry("POST /admin-api/rental/order/cancel", "reason " + STAFF_NOTE),
            entry("POST /admin-api/rental/return-registration/{id}/review", "note " + STAFF_NOTE),
            entry("PUT /admin-api/rental/manual-review/close", "resolutionNote " + STAFF_NOTE),
            entry("PUT /admin-api/rental/manual-review/resolve", "resolutionNote " + STAFF_NOTE),
            entry("POST /admin-api/rental/staff/inspection", "note " + STAFF_NOTE),
            entry("POST /admin-api/rental/staff/issues", "note " + STAFF_NOTE),
            entry("POST /admin-api/rental/staff/issues/action", "note " + STAFF_NOTE),
            entry("POST /xianyu/webhooks/order", XIANYU_PUSH),
            entry("POST /xianyu/webhooks/product", XIANYU_PUSH));

    @Test
    void everyEndpointThatSeemsToTakeCustomerDataKeepsItOutOfTheLogs() {
        assertThat(problems(CONTROLLERS, NOT_CUSTOMER_DATA)).isEmpty();
    }

    @Test
    void everyCustomerDataUrlBelongsToAnEndpoint() {
        assertThat(urlProblems(customerDataUrls(), endpoints(CONTROLLERS))).isEmpty();
    }

    @Test
    void customerDataUrlWithAPathVariableIsReported() {
        List<Endpoint> fixtures = endpoints(FIXTURE_CONTROLLERS);

        assertThat(urlProblems(List.of("/admin-api/rental/log-guard-fixture/{orderId}/note"), fixtures)).containsExactly(
                "RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS 里的 /admin-api/rental/log-guard-fixture/{orderId}/note "
                        + "带路径变量，servlet 按字面匹配，运行时对不上：路径变量那一段起改成 /*，"
                        + "例如 /admin-api/rental/log-guard-fixture/*");
        assertThat(problems(FIXTURE_CONTROLLERS, Map.of(), List.of("/admin-api/rental/log-guard-fixture/{orderId}/note")))
                .anyMatch(problem -> problem.startsWith("POST /admin-api/rental/log-guard-fixture/{orderId}/note 的请求里有"));
    }

    private static List<String> urlProblems(Collection<String> urls, List<Endpoint> endpoints) {
        List<String> problems = new ArrayList<>();
        for (String url : urls) {
            if (url.contains("{")) {
                String prefix = url.substring(0, url.indexOf('{'));
                problems.add("RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS 里的 " + url
                        + " 带路径变量，servlet 按字面匹配，运行时对不上：路径变量那一段起改成 /*，例如 " + prefix + "*");
            } else if (endpoints.stream().noneMatch(endpoint -> servletPatternMatches(url, endpoint.path()))) {
                problems.add("RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS 里的 " + url
                        + " 对不上任何接口：改成接口的实际路径，或者删掉");
            }
        }
        return problems;
    }

    @Test
    void newEndpointWithACustomerMobileAndNoLogHandlingIsReported() {
        assertThat(problems(FIXTURE_CONTROLLERS, Map.of())).contains(
                "POST /admin-api/rental/log-guard-fixture/order 的请求里有 customerMobile，像客户资料，但日志没处理："
                        + "把路径加进 RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS；"
                        + "确认不是客户资料，就加进本测试的 NOT_CUSTOMER_DATA 并写明原因");
    }

    @Test
    void multipartPartNamedLikeCustomerDataIsReported() {
        assertThat(problems(FIXTURE_CONTROLLERS, Map.of())).contains(
                "POST /admin-api/rental/log-guard-fixture/photo 的请求里有 customerMobile，像客户资料，但日志没处理："
                        + "把路径加进 RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS；"
                        + "确认不是客户资料，就加进本测试的 NOT_CUSTOMER_DATA 并写明原因");
    }

    private static List<String> problems(String basePackage, Map<String, String> notCustomerData) {
        return problems(basePackage, notCustomerData, customerDataUrls());
    }

    private static List<String> problems(String basePackage, Map<String, String> notCustomerData,
                                         Collection<String> customerDataUrls) {
        Map<String, List<String>> unhandled = new TreeMap<>();
        for (Endpoint endpoint : endpoints(basePackage)) {
            List<String> suspicious = endpoint.fields().stream()
                    .filter(field -> looksLikeCustomerData(field.substring(field.lastIndexOf('.') + 1)))
                    .toList();
            if (!suspicious.isEmpty()
                    && customerDataUrls.stream().noneMatch(url -> servletPatternMatches(url, endpoint.path()))) {
                unhandled.put(endpoint.key(), suspicious);
            }
        }
        List<String> problems = new ArrayList<>();
        unhandled.forEach((endpoint, fields) -> {
            if (!notCustomerData.containsKey(endpoint)) {
                problems.add(endpoint + " 的请求里有 " + String.join("、", fields) + "，像客户资料，但日志没处理："
                        + "把路径加进 RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS；"
                        + "确认不是客户资料，就加进本测试的 NOT_CUSTOMER_DATA 并写明原因");
            }
        });
        notCustomerData.keySet().stream().filter(endpoint -> !unhandled.containsKey(endpoint)).sorted()
                .forEach(endpoint -> problems.add("NOT_CUSTOMER_DATA 里的 " + endpoint + " 已经不用说明："
                        + "接口没了、请求里不再有像客户资料的字段，或者已经在 "
                        + "RentalCustomerDataWebConfiguration.CUSTOMER_DATA_URLS 里，从本测试删掉这一条"));
        return problems;
    }

    private static Collection<String> customerDataUrls() {
        return new RentalCustomerDataWebConfiguration().rentalCustomerDataHiddenFromLogsFilter().getUrlPatterns();
    }

    private static boolean looksLikeCustomerData(String field) {
        String lower = field.toLowerCase(Locale.ROOT);
        return field.equals("name") || field.endsWith("Name")
                || Arrays.stream(field.split("(?<=[a-z0-9])(?=[A-Z])|_"))
                .anyMatch(word -> word.toLowerCase(Locale.ROOT).startsWith("tel"))
                || CUSTOMER_DATA_WORDS.stream().anyMatch(lower::contains);
    }

    private static boolean servletPatternMatches(String pattern, String path) {
        if (pattern.contains("{")) {
            return false;
        }
        if (pattern.endsWith("/*")) {
            String base = pattern.substring(0, pattern.length() - 2);
            return path.equals(base) || path.startsWith(base + "/");
        }
        return pattern.equals(path);
    }

    private static List<Endpoint> endpoints(String basePackage) {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Endpoint> endpoints = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents(basePackage)) {
            Class<?> type = ClassUtils.resolveClassName(candidate.getBeanClassName(), null);
            String prefix = RentalLogPrivacyHarness.apiPathPrefixes().entrySet().stream()
                    .filter(entry -> entry.getValue().test(type)).map(Map.Entry::getKey).findFirst().orElse("");
            List<String> typePaths = paths(AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class));
            for (Method method : type.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                List<String> fields = requestFields(method);
                List<String> verbs = mapping.method().length == 0 ? List.of("ANY")
                        : Arrays.stream(mapping.method()).map(Enum::name).toList();
                for (String typePath : typePaths) {
                    for (String methodPath : paths(mapping)) {
                        for (String verb : verbs) {
                            endpoints.add(new Endpoint(verb, prefix + typePath + methodPath, fields));
                        }
                    }
                }
            }
        }
        return endpoints;
    }

    private static List<String> paths(RequestMapping mapping) {
        return mapping == null || mapping.path().length == 0 ? List.of("") : List.of(mapping.path());
    }

    private static List<String> requestFields(Method method) {
        List<String> fields = new ArrayList<>();
        boolean bodyBound = false;
        boolean readsTheRequest = false;
        for (Parameter parameter : method.getParameters()) {
            assertThat(parameter.isNamePresent()).as("编译 %s 时要带 -parameters", method).isTrue();
            Class<?> type = parameter.getType();
            RequestParam requestParam = AnnotatedElementUtils.findMergedAnnotation(parameter, RequestParam.class);
            PathVariable pathVariable = AnnotatedElementUtils.findMergedAnnotation(parameter, PathVariable.class);
            CookieValue cookieValue = AnnotatedElementUtils.findMergedAnnotation(parameter, CookieValue.class);
            RequestPart requestPart = AnnotatedElementUtils.findMergedAnnotation(parameter, RequestPart.class);
            if (requestParam != null) {
                fields.add(nameOr(requestParam.name(), parameter));
            } else if (requestPart != null) {
                fields.add(nameOr(requestPart.name(), parameter));
                collectFields(parameter.getParameterizedType(), "", fields, new HashSet<>());
            } else if (pathVariable != null) {
                fields.add(nameOr(pathVariable.name(), parameter));
            } else if (cookieValue != null) {
                fields.add(nameOr(cookieValue.name(), parameter));
            } else if (parameter.isAnnotationPresent(RequestBody.class)) {
                bodyBound = true;
                if (opaque(parameter.getParameterizedType())) {
                    fields.add("body");
                } else {
                    collectFields(parameter.getParameterizedType(), "", fields, new HashSet<>());
                }
            } else if (ServletRequest.class.isAssignableFrom(type) || InputStream.class.isAssignableFrom(type)
                    || Reader.class.isAssignableFrom(type)) {
                readsTheRequest = true;
            } else if (BeanUtils.isSimpleProperty(type)) {
                fields.add(parameter.getName());
            } else {
                collectFields(parameter.getParameterizedType(), "", fields, new HashSet<>());
            }
        }
        if (readsTheRequest && !bodyBound) {
            fields.add("body");
        }
        return fields;
    }

    private static String nameOr(String declared, Parameter parameter) {
        return declared.isEmpty() ? parameter.getName() : declared;
    }

    private static boolean opaque(Type type) {
        Class<?> raw = rawClass(type);
        return raw == String.class || raw == byte[].class || raw == Object.class
                || Map.class.isAssignableFrom(raw) || JsonNode.class.isAssignableFrom(raw);
    }

    private static void collectFields(Type type, String path, List<String> fields, Set<Class<?>> visiting) {
        for (Class<?> element : elementClasses(type).toList()) {
            if (!introspectable(element) || !visiting.add(element)) {
                continue;
            }
            if (element.isRecord()) {
                for (RecordComponent component : element.getRecordComponents()) {
                    fields.add(path + component.getName());
                    collectFields(component.getGenericType(), path + component.getName() + ".", fields, visiting);
                }
            } else {
                for (Class<?> level = element; introspectable(level); level = level.getSuperclass()) {
                    for (Field field : level.getDeclaredFields()) {
                        if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                            fields.add(path + field.getName());
                            collectFields(field.getGenericType(), path + field.getName() + ".", fields, visiting);
                        }
                    }
                }
            }
            visiting.remove(element);
        }
    }

    private static Stream<Class<?>> elementClasses(Type type) {
        if (type instanceof ParameterizedType parameterized) {
            return Arrays.stream(parameterized.getActualTypeArguments()).flatMap(RentalCustomerDataEndpointGuardTest::elementClasses);
        }
        if (type instanceof GenericArrayType array) {
            return elementClasses(array.getGenericComponentType());
        }
        if (type instanceof Class<?> array && array.isArray()) {
            return elementClasses(array.getComponentType());
        }
        return type instanceof Class<?> element ? Stream.of(element) : Stream.empty();
    }

    private static Class<?> rawClass(Type type) {
        if (type instanceof ParameterizedType parameterized) {
            return (Class<?>) parameterized.getRawType();
        }
        return type instanceof Class<?> raw ? raw : Object.class;
    }

    private static boolean introspectable(Class<?> type) {
        return type != null && !type.isPrimitive() && !type.isEnum() && !type.isArray() && !type.isInterface()
                && Stream.of("java.", "jakarta.", "org.springframework.", "com.fasterxml.")
                .noneMatch(type.getName()::startsWith);
    }

    private record Endpoint(String method, String path, List<String> fields) {

        String key() {
            return method + " " + path;
        }

    }

}
