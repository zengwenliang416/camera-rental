package cn.iocoder.yudao.module.rental.controller;

import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.rental.controller.admin.rental.RentalOrderManualController;
import cn.iocoder.yudao.module.rental.controller.admin.rental.RentalStaffOfflineController;
import cn.iocoder.yudao.module.rental.controller.admin.rental.RentalStaffOrderController;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CommandResult;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.XianyuOrderController;
import cn.iocoder.yudao.module.rental.controller.app.returnregistration.AppReturnRegistrationController;
import cn.iocoder.yudao.module.rental.controller.webhook.logistics.Kuaidi100TrackingWebhookController;
import cn.iocoder.yudao.module.rental.dal.dataobject.logistics.RentalDeliveryDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.returnregistration.RentalReturnRegistrationDO;
import cn.iocoder.yudao.module.rental.dal.mysql.logistics.RentalDeliveryMapper;
import cn.iocoder.yudao.module.rental.integration.logistics.kuaidi100.Kuaidi100CallbackService;
import cn.iocoder.yudao.module.rental.integration.logistics.kuaidi100.Kuaidi100Signer;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryConcertService;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryTripService;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineHandoverService;
import cn.iocoder.yudao.module.rental.service.admin.RentalStaffOrderService;
import cn.iocoder.yudao.module.rental.service.admin.ShipmentOcrService;
import cn.iocoder.yudao.module.rental.service.admin.XianyuOrderAdminService;
import cn.iocoder.yudao.module.rental.service.admin.XianyuOrderRemarkReparseService;
import cn.iocoder.yudao.module.rental.service.admin.XianyuOrderRentalPeriodService;
import cn.iocoder.yudao.module.rental.service.admin.XianyuOrderShipService;
import cn.iocoder.yudao.module.rental.service.logistics.LogisticsHashing;
import cn.iocoder.yudao.module.rental.service.logistics.RentalDeliveryInboxService;
import cn.iocoder.yudao.module.rental.service.rental.RentalAddressParseResult;
import cn.iocoder.yudao.module.rental.service.rental.RentalAddressParseService;
import cn.iocoder.yudao.module.rental.service.rental.RentalManualOrderService;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationAttachmentService;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationModels.Receipt;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationModels.UploadAuthorization;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationOrderVerificationService;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationOrderVerificationService.VerifiedSession;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationPublicService;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationRateLimitService;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationResolver;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationSecurityAuditService;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationSessionCookieService;
import cn.iocoder.yudao.module.rental.service.returnregistration.ReturnRegistrationSubmissionService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.UNAUTHORIZED;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.OPERATOR_ID;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.claimingToBeEncrypted;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.failingAfterTheAccessLog;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.json;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Named.named;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class RentalCustomerDataLogPrivacyTest {

    private static final String PHONE = "19900005678";
    private static final String NAME = "假名测试丙号";
    private static final String ADDRESS = "虚构省不存在市幻想路 8 号";
    private static final String[] CUSTOMER_DATA = {PHONE, NAME, ADDRESS};
    private static final String PASTED = NAME + " " + PHONE + " " + ADDRESS;

    private static final String SESSION = "session-token-0001";
    private static final String CALLBACK_TOKEN = "callback-token-0001";
    private static final String CALLBACK_SALT = "callback-salt-0001";
    private static final String TRACKING = "{\"status\":\"shutdown\",\"lastResult\":{\"data\":[{\"context\":\"已签收，签收人 "
            + NAME + "，电话 " + PHONE + "\"}]}}";

    private final Services services = new Services();
    private final RentalLogPrivacyHarness harness = new RentalLogPrivacyHarness(services.controllers());

    @AfterEach
    void stopCapturingTheServiceLog() {
        harness.stop();
    }

    static Stream<Named<Endpoint>> endpoints() {
        return Stream.of(
                Endpoint.json("/admin-api/rental/address/parse", "{\"text\":\"" + PASTED + "\"}",
                        s -> when(s.addresses.parse(any())).thenReturn(new RentalAddressParseResult(
                                NAME, PHONE, ADDRESS, null, null, null, null, "LOCAL", true, List.of())),
                        (s, failure) -> when(s.addresses.parse(any())).thenThrow(failure),
                        s -> verify(s.addresses).parse(PASTED)),
                Endpoint.query("/admin-api/rental/customer/suggest", Map.of("mobile", PHONE, "name", NAME),
                        s -> when(s.orders.suggestCustomer(any())).thenReturn(null),
                        (s, failure) -> when(s.orders.suggestCustomer(any())).thenThrow(failure),
                        s -> verify(s.orders).suggestCustomer(PHONE)),
                Endpoint.json("/admin-api/rental/order/create-manual", "{\"items\":[{\"modelCode\":\"A7M4\",\"quantity\":1,"
                                + "\"deviceIds\":[1],\"rentAmount\":10000}],\"billableStartDate\":\"2027-01-02\","
                                + "\"billableEndDate\":\"2027-01-03\",\"delivery\":{\"method\":\"ERRAND\",\"receiverName\":\""
                                + NAME + "\",\"receiverMobile\":\"" + PHONE + "\",\"receiverAddress\":\"" + ADDRESS
                                + "\"},\"customer\":{\"name\":\"" + NAME + "\",\"mobile\":\"" + PHONE + "\"}}",
                        s -> when(s.orders.createManualOrder(any())).thenReturn(null),
                        (s, failure) -> when(s.orders.createManualOrder(any())).thenThrow(failure),
                        s -> verify(s.orders).createManualOrder(argThat(order ->
                                ADDRESS.equals(order.getDelivery().getReceiverAddress())))),
                Endpoint.json("/admin-api/rental/staff/offline/checkout", "{\"deviceId\":1,\"requestKey\":\"checkout-0001\","
                                + "\"customerMobile\":\"" + PHONE + "\",\"customerName\":\"" + NAME + "\"}",
                        s -> when(s.handovers.checkout(any(), any())).thenReturn(new CommandResult()),
                        (s, failure) -> when(s.handovers.checkout(any(), any())).thenThrow(failure),
                        s -> verify(s.handovers).checkout(argThat(request -> PHONE.equals(request.getCustomerMobile())),
                                any())),
                Endpoint.json("/admin-api/rental/staff/offline/checkin", "{\"deviceId\":1,\"handoverId\":2,"
                                + "\"requestKey\":\"checkin-0001\",\"result\":\"PROBLEM\",\"note\":\"" + PASTED + "\"}",
                        s -> when(s.handovers.checkin(any(), any())).thenReturn(new CommandResult()),
                        (s, failure) -> when(s.handovers.checkin(any(), any())).thenThrow(failure),
                        s -> verify(s.handovers).checkin(argThat(request -> PASTED.equals(request.getNote())), any())),
                Endpoint.query("/admin-api/rental/order/staff-page", Map.of("keyword", NAME + PHONE, "pageNo", "1"),
                        s -> when(s.staffOrders.getPage(any())).thenReturn(PageResult.empty()),
                        (s, failure) -> when(s.staffOrders.getPage(any())).thenThrow(failure),
                        s -> verify(s.staffOrders).getPage(argThat(request -> (NAME + PHONE).equals(request.getKeyword())))),
                Endpoint.query("/admin-api/rental/order/staff-channel-page", Map.of("keyword", ADDRESS, "pageNo", "1"),
                        s -> when(s.staffOrders.getChannelPage(any())).thenReturn(PageResult.empty()),
                        (s, failure) -> when(s.staffOrders.getChannelPage(any())).thenThrow(failure),
                        s -> verify(s.staffOrders).getChannelPage(argThat(request -> ADDRESS.equals(request.getKeyword())))),
                Endpoint.query("/admin-api/rental/xianyu/order/pending-ship/page", Map.of("keyword", NAME + PHONE),
                        s -> when(s.xianyuShipments.searchPendingOrders(any())).thenReturn(PageResult.empty()),
                        (s, failure) -> when(s.xianyuShipments.searchPendingOrders(any())).thenThrow(failure),
                        s -> verify(s.xianyuShipments).searchPendingOrders(argThat(request ->
                                (NAME + PHONE).equals(request.getKeyword())))),
                Endpoint.query("/admin-api/rental/xianyu/order/page", Map.of("receiverMobile", PHONE, "pageNo", "1"),
                        s -> when(s.xianyuOrders.getOrderPage(any())).thenReturn(PageResult.empty()),
                        (s, failure) -> when(s.xianyuOrders.getOrderPage(any())).thenThrow(failure),
                        s -> verify(s.xianyuOrders).getOrderPage(argThat(request ->
                                PHONE.equals(request.getReceiverMobile())))),
                Endpoint.json("/app-api/rental/return-registration/verify", "{\"orderNo\":\"VRF-0000000001\","
                                + "\"mobileLast4\":\"" + PHONE + "\",\"machineCode\":\"machine-0001\"}",
                        s -> when(s.verifications.verify(any(), any(), any()))
                                .thenReturn(new VerifiedSession(SESSION, 5L, null)),
                        (s, failure) -> when(s.verifications.verify(any(), any(), any())).thenThrow(failure),
                        s -> verify(s.verifications).verify("VRF-0000000001", PHONE, "machine-0001")),
                Endpoint.json("/app-api/rental/return-registration/simple-submit", "{\"orderNo\":\"VRF-0000000001\","
                                + "\"senderMobile\":\"" + PHONE + "\",\"machineCode\":\"machine-0001\","
                                + "\"returnMethod\":\"EXPRESS\"}",
                        s -> {
                            s.verifiedSession();
                            when(s.submissions.submitSimple(any(), any(), any(), any(), any(), any(), any()))
                                    .thenReturn(new Receipt("FORM-0001", "SUBMITTED", null, null, null));
                        },
                        (s, failure) -> {
                            s.verifiedSession();
                            when(s.submissions.submitSimple(any(), any(), any(), any(), any(), any(), any()))
                                    .thenThrow(failure);
                        },
                        s -> verify(s.submissions).submitSimple(eq(SESSION), eq(PHONE), eq("machine-0001"), any(), any(),
                                eq("EXPRESS"), any())),
                Endpoint.json("/app-api/rental/return-registration/submit", "{\"orderNo\":\"VRF-0000000001\","
                                + "\"carrierCode\":\"SF\",\"carrierName\":\"顺丰速运\",\"waybillNo\":\"SF0000000000001\","
                                + "\"shippedDate\":\"2027-01-05\",\"serials\":[\"SN-0001\"],\"attachmentIds\":[3],"
                                + "\"issueDescription\":\"镜头有划痕，联系 " + PASTED + "\",\"idempotencyKey\":\"submit-0001\"}",
                        s -> {
                            when(s.resolver.requireSession(SESSION)).thenReturn(new RentalReturnRegistrationDO().setId(5L));
                            when(s.submissions.submit(any(), any()))
                                    .thenReturn(new Receipt("FORM-0001", "SUBMITTED", null, null, null));
                        },
                        (s, failure) -> when(s.submissions.submit(any(), any())).thenThrow(failure),
                        s -> verify(s.submissions).submit(eq(SESSION), argThat(submission ->
                                submission.issueDescription().contains(PHONE)))),
                Endpoint.json("/app-api/rental/return-registration/upload-authorizations", "{\"category\":\"PACKAGE\","
                                + "\"name\":\"" + NAME + PHONE + ".jpg\",\"contentType\":\"image/jpeg\"}",
                        s -> when(s.attachments.authorize(any(), any(), any(), any())).thenReturn(new UploadAuthorization(
                                3L, 1L, "return/3.jpg", "https://upload.invalid/3", "PACKAGE", "image/jpeg", 1024, 60)),
                        (s, failure) -> when(s.attachments.authorize(any(), any(), any(), any())).thenThrow(failure),
                        s -> verify(s.attachments).authorize(SESSION, "PACKAGE", NAME + PHONE + ".jpg", "image/jpeg")),
                Endpoint.form("/rental/webhooks/kuaidi100/tracking/" + CALLBACK_TOKEN,
                        Map.of("param", TRACKING, "sign", new Kuaidi100Signer().signCallback(TRACKING, CALLBACK_SALT)),
                        s -> {
                            RentalDeliveryDO delivery = RentalDeliveryDO.builder()
                                    .id(9L).callbackToken(CALLBACK_TOKEN).callbackSalt(CALLBACK_SALT).build();
                            delivery.setTenantId(1L);
                            when(s.deliveries.selectCallbackCandidatesByTokenHash(any())).thenReturn(List.of(delivery));
                        },
                        (s, failure) -> when(s.deliveries.selectCallbackCandidatesByTokenHash(any())).thenThrow(failure),
                        s -> verify(s.inbox).accept(eq("KUAIDI100"), eq(9L), isNull(), anyString(), eq(TRACKING))))
                .map(endpoint -> named(endpoint.method() + " " + endpoint.path(), endpoint));
    }

    static Stream<Named<Endpoint>> jsonEndpoints() {
        return endpoints().filter(endpoint -> endpoint.getPayload().json() != null);
    }

    static Stream<Named<Endpoint>> adminEndpoints() {
        return endpoints().filter(endpoint -> endpoint.getPayload().admin());
    }

    static Stream<Named<Endpoint>> apiEndpoints() {
        return endpoints().filter(endpoint -> endpoint.getPayload().api());
    }

    static Stream<Arguments> unreadableBodies() {
        List<Named<UnaryOperator<String>>> damages = List.of(
                named("closing brace missing", RentalCustomerDataLogPrivacyTest::withoutClosingBrace),
                named("phone typed without quotes", body -> "{\"padding\":tel" + PHONE + "}"),
                named("1 MB before the customer data and the closing brace missing", body -> withoutClosingBrace(
                        "{\"padding\":\"" + "x".repeat(1 << 20) + "\"," + body.substring(1))));
        return jsonEndpoints().flatMap(endpoint -> damages.stream().map(damage -> Arguments.of(endpoint, damage)));
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void customerDataReachesTheServiceButNoLog(Endpoint endpoint) throws Exception {
        endpoint.answer().accept(services);

        harness.perform(endpoint.request()).andExpect(endpoint.succeeded());

        endpoint.received().accept(services);
        assertThat(harness.errorLogs()).isEmpty();
        assertAccessLogged(endpoint, endpoint.admin() ? OPERATOR_ID : null);
        assertThat(harness.serviceLogText()).contains("[preHandle][开始请求 URL(" + endpoint.path() + ") 无参数]");
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void serviceFailureCarryingCustomerDataIsTracedWithoutIt(Endpoint endpoint) throws Exception {
        endpoint.failure().accept(services, new CannotAcquireLockException(
                "insert into rental_customer values ('" + NAME + "', '" + PHONE + "')",
                new SQLException("Lock wait timeout exceeded: " + ADDRESS)));

        harness.perform(endpoint.request()).andExpect(jsonPath("$.code").value(500));

        assertServerErrorTraced(endpoint);
        assertThat(harness.errorLog().getExceptionRootCauseMessage()).contains(SQLException.class.getSimpleName());
        assertThat(harness.serviceLogText()).contains(CannotAcquireLockException.class.getName(),
                SQLException.class.getName());
        assertAccessLogged(endpoint, endpoint.admin() ? OPERATOR_ID : null);
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void failureWithoutAStackTraceIsTracedWithoutCustomerData(Endpoint endpoint) throws Exception {
        endpoint.failure().accept(services, new FailureWithoutAStackTrace(PASTED));

        harness.perform(endpoint.request()).andExpect(jsonPath("$.code").value(500));

        assertServerErrorLogged(endpoint);
        assertThat(harness.errorLog().getExceptionRootCauseMessage())
                .contains(FailureWithoutAStackTrace.class.getName());
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    @ParameterizedTest
    @MethodSource("unreadableBodies")
    void unreadableBodyIsTracedWithoutCustomerData(Endpoint endpoint, UnaryOperator<String> damage) throws Exception {
        harness.perform(endpoint.request(damage.apply(endpoint.json()))).andExpect(jsonPath("$.code").value(500));

        assertServerErrorTraced(endpoint);
        assertThat(harness.errorLog().getExceptionName()).isEqualTo(HttpMessageNotReadableException.class.getName());
        assertThat(harness.serviceLogText()).contains(HttpMessageNotReadableException.class.getName());
        assertAccessLogged(endpoint, endpoint.admin() ? OPERATOR_ID : null);
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    @ParameterizedTest
    @MethodSource("adminEndpoints")
    void expiredLoginLeavesNoCustomerDataInAnyLog(Endpoint endpoint) throws Exception {
        harness.perform(endpoint.requestWithoutLogin()).andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));

        assertThat(harness.errorLogs()).isEmpty();
        assertAccessLogged(endpoint, null);
        assertThat(harness.accessLog().getResultCode()).isEqualTo(UNAUTHORIZED.getCode());
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    static Stream<Arguments> queryFieldsOfAnotherType() {
        return Stream.of(
                Arguments.of("/admin-api/rental/order/staff-page", "pageNo"),
                Arguments.of("/admin-api/rental/order/staff-page", "orderDateStart"),
                Arguments.of("/admin-api/rental/order/staff-channel-page", "orderDateEnd"),
                Arguments.of("/admin-api/rental/xianyu/order/pending-ship/page", "shopId"),
                Arguments.of("/admin-api/rental/xianyu/order/page", "startDate"),
                Arguments.of("/admin-api/rental/xianyu/order/page", "unremarked"));
    }

    @ParameterizedTest(name = "{0}?{1}=<customer data>")
    @MethodSource("queryFieldsOfAnotherType")
    void customerDataTypedIntoAQueryFieldOfAnotherTypeIsNotEchoed(String path, String field) throws Exception {
        harness.perform(loggedIn(get(path).param(field, NAME + PHONE)))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("请求参数类型错误"));

        assertThat(harness.errorLogs()).isEmpty();
        assertThat(harness.accessLog().getResultMsg()).isEqualTo("请求参数类型错误");
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    @Test
    void validationMessageStaysWithoutTheValueThatFailedIt() throws Exception {
        harness.perform(json("/app-api/rental/return-registration/simple-submit",
                        "{\"senderMobile\":\"" + NAME + "\",\"machineCode\":\"machine-0001\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("请求参数不正确:发件人手机号格式不正确"));

        assertThat(harness.accessLog().getResultMsg()).isEqualTo("请求参数不正确:发件人手机号格式不正确");
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    @ParameterizedTest
    @MethodSource("jsonEndpoints")
    void plainBodyClaimingToBeEncryptedIsTracedWithoutCustomerData(Endpoint endpoint) throws Exception {
        harness.perform(claimingToBeEncrypted(endpoint.request())).andExpect(jsonPath("$.code").value(500));

        ApiErrorLogCreateReqDTO logged = harness.errorLog();
        assertThat(logged.getRequestUrl()).isEqualTo(endpoint.path());
        assertThat(logged.getExceptionTime()).isNotNull();
        assertThat(logged.getExceptionName()).isNotBlank();
        assertThat(logged.getExceptionStackTrace()).startsWith(logged.getExceptionName()).contains("\tat ");
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    @ParameterizedTest
    @MethodSource("apiEndpoints")
    void failureAfterTheAccessLogKeepsOnlyTheExceptionType(Endpoint endpoint) {
        assertThatThrownBy(() -> harness.perform(failingAfterTheAccessLog(endpoint.request(), "rejected " + PASTED)))
                .isInstanceOf(IllegalStateException.class);

        ApiAccessLogCreateReqDTO logged = harness.accessLog();
        assertThat(logged.getRequestUrl()).isEqualTo(endpoint.path());
        assertThat(logged.getResultCode()).isEqualTo(500);
        assertThat(logged.getResultMsg()).isEqualTo(IllegalStateException.class.getName());
        harness.assertNoneOfTheseInAnyLog(CUSTOMER_DATA);
    }

    static Stream<Arguments> otherEndpoints() {
        return Stream.of(
                Arguments.of(named("POST /admin-api/rental/order/confirm-outbound",
                        Endpoint.json("/admin-api/rental/order/confirm-outbound?from=list-page", "{\"orderId\":42}",
                                s -> { }, (s, failure) -> doThrow(failure).when(s.orders).confirmOutbound(42L), s -> { })),
                        new String[]{"orderId", "42", "list-page"}),
                Arguments.of(named("GET /admin-api/rental/xianyu/order/ship/status",
                        Endpoint.query("/admin-api/rental/xianyu/order/ship/status",
                                Map.of("channelOrderId", "42", "idempotencyKey", "ship-0042"),
                                s -> { }, (s, failure) -> when(s.xianyuShipments.shipmentStatus(42L, "ship-0042"))
                                        .thenThrow(failure), s -> { })),
                        new String[]{"channelOrderId", "42", "ship-0042"}));
    }

    @ParameterizedTest
    @MethodSource("otherEndpoints")
    void otherEndpointsKeepTheRequestAndTheExceptionMessageInTheirErrorLog(Endpoint endpoint, String[] request)
            throws Exception {
        endpoint.failure().accept(services, new CannotAcquireLockException("order 42 is locked"));

        harness.perform(endpoint.request()).andExpect(jsonPath("$.code").value(500));

        assertThat(harness.errorLog().getRequestParams()).contains(request);
        assertThat(harness.errorLog().getExceptionMessage()).contains("order 42 is locked");
        assertThat(harness.errorLog().getExceptionStackTrace()).contains("order 42 is locked");
        assertThat(harness.serviceLogText()).contains("order 42 is locked");
        assertThat(harness.accessLog().getRequestParams()).contains(request);
    }

    @ParameterizedTest
    @MethodSource("otherEndpoints")
    void otherEndpointsKeepTheRequestInTheAccessLogWhenTheLoginExpired(Endpoint endpoint, String[] request)
            throws Exception {
        harness.perform(endpoint.requestWithoutLogin()).andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));

        assertThat(harness.accessLog().getRequestParams()).contains(request);
    }

    @ParameterizedTest
    @MethodSource("otherEndpoints")
    void otherEndpointsKeepTheExceptionMessageInTheAccessLogWhenAFilterFails(Endpoint endpoint, String[] request) {
        assertThatThrownBy(() -> harness.perform(failingAfterTheAccessLog(endpoint.request(), "order 42 is locked")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(harness.accessLog().getRequestParams()).contains(request);
        assertThat(harness.accessLog().getResultMsg()).contains("order 42 is locked");
    }

    static Stream<Arguments> otherEndpointsWithABody() {
        return otherEndpoints().filter(arguments ->
                ((Named<?>) arguments.get()[0]).getPayload() instanceof Endpoint endpoint && endpoint.json() != null);
    }

    @ParameterizedTest
    @MethodSource("otherEndpointsWithABody")
    void otherEndpointsKeepTheRequestInTheErrorLogWhenDecryptionFails(Endpoint endpoint, String[] request)
            throws Exception {
        harness.perform(claimingToBeEncrypted(endpoint.request())).andExpect(jsonPath("$.code").value(500));

        assertThat(harness.errorLog().getRequestParams()).contains(request);
    }

    private void assertServerErrorTraced(Endpoint endpoint) {
        assertServerErrorLogged(endpoint);
        assertThat(harness.errorLog().getExceptionStackTrace())
                .startsWith(harness.errorLog().getExceptionName()).contains("\tat ");
    }

    private void assertServerErrorLogged(Endpoint endpoint) {
        ApiErrorLogCreateReqDTO logged = harness.errorLog();
        assertThat(logged.getRequestUrl()).isEqualTo(endpoint.path());
        assertThat(logged.getUserId()).isEqualTo(endpoint.admin() ? OPERATOR_ID : null);
        assertThat(logged.getExceptionTime()).isNotNull();
        assertThat(logged.getExceptionName()).isNotBlank();
    }

    private void assertAccessLogged(Endpoint endpoint, Long userId) {
        if (!endpoint.api()) {
            assertThat(harness.accessLogs()).isEmpty();
            return;
        }
        ApiAccessLogCreateReqDTO logged = harness.accessLog();
        assertThat(logged.getRequestUrl()).isEqualTo(endpoint.path());
        assertThat(logged.getUserId()).isEqualTo(userId);
    }

    private static String withoutClosingBrace(String json) {
        return json.substring(0, json.length() - 1);
    }

    private record Endpoint(String method, String path, String query, String json, Map<String, String> params,
                            Consumer<Services> answer, BiConsumer<Services, RuntimeException> failure,
                            Consumer<Services> received) {

        static Endpoint json(String url, String json, Consumer<Services> answer,
                             BiConsumer<Services, RuntimeException> failure, Consumer<Services> received) {
            String[] pathAndQuery = url.split("\\?", 2);
            return new Endpoint("POST", pathAndQuery[0], pathAndQuery.length > 1 ? pathAndQuery[1] : null, json,
                    Map.of(), answer, failure, received);
        }

        static Endpoint query(String path, Map<String, String> params, Consumer<Services> answer,
                              BiConsumer<Services, RuntimeException> failure, Consumer<Services> received) {
            return new Endpoint("GET", path, null, null, params, answer, failure, received);
        }

        static Endpoint form(String path, Map<String, String> params, Consumer<Services> answer,
                             BiConsumer<Services, RuntimeException> failure, Consumer<Services> received) {
            return new Endpoint("POST", path, null, null, params, answer, failure, received);
        }

        boolean admin() {
            return path.startsWith("/admin-api/");
        }

        boolean api() {
            return admin() || path.startsWith("/app-api/");
        }

        ResultMatcher succeeded() {
            return api() ? jsonPath("$.code").value(0) : jsonPath("$.result").value(true);
        }

        MockHttpServletRequestBuilder request() {
            return request(json);
        }

        MockHttpServletRequestBuilder request(String body) {
            MockHttpServletRequestBuilder request = requestWithoutLogin(body);
            return admin() ? loggedIn(request) : request;
        }

        MockHttpServletRequestBuilder requestWithoutLogin() {
            return requestWithoutLogin(json);
        }

        private MockHttpServletRequestBuilder requestWithoutLogin(String body) {
            String url = query == null ? path : path + "?" + query;
            MockHttpServletRequestBuilder request;
            if (body != null) {
                request = RentalLogPrivacyHarness.json(url, body);
            } else if ("GET".equals(method)) {
                request = get(url);
            } else {
                request = post(url).contentType(MediaType.APPLICATION_FORM_URLENCODED);
            }
            params.forEach(request::param);
            return path.startsWith("/app-api/")
                    ? request.cookie(new Cookie(ReturnRegistrationSessionCookieService.COOKIE_NAME, SESSION))
                    : request;
        }

    }

    private static final class FailureWithoutAStackTrace extends RuntimeException {

        FailureWithoutAStackTrace(String message) {
            super(message, null, false, false);
        }

    }

    private static final class Services {

        final RentalManualOrderService orders = mock(RentalManualOrderService.class);
        final RentalAddressParseService addresses = mock(RentalAddressParseService.class);
        final RentalOfflineHandoverService handovers = mock(RentalOfflineHandoverService.class);
        final RentalStaffOrderService staffOrders = mock(RentalStaffOrderService.class);
        final XianyuOrderAdminService xianyuOrders = mock(XianyuOrderAdminService.class);
        final XianyuOrderShipService xianyuShipments = mock(XianyuOrderShipService.class);
        final ReturnRegistrationOrderVerificationService verifications =
                mock(ReturnRegistrationOrderVerificationService.class);
        final ReturnRegistrationSubmissionService submissions = mock(ReturnRegistrationSubmissionService.class);
        final ReturnRegistrationAttachmentService attachments = mock(ReturnRegistrationAttachmentService.class);
        final ReturnRegistrationResolver resolver = mock(ReturnRegistrationResolver.class);
        final RentalDeliveryMapper deliveries = mock(RentalDeliveryMapper.class);
        final RentalDeliveryInboxService inbox = mock(RentalDeliveryInboxService.class);

        Object[] controllers() {
            return new Object[]{
                    new RentalOrderManualController(orders, addresses),
                    new RentalStaffOfflineController(handovers, mock(RentalCarryTripService.class),
                            mock(RentalCarryConcertService.class)),
                    new RentalStaffOrderController(staffOrders),
                    new XianyuOrderController(xianyuOrders, mock(XianyuOrderRemarkReparseService.class),
                            xianyuShipments, mock(ShipmentOcrService.class),
                            mock(XianyuOrderRentalPeriodService.class)),
                    new AppReturnRegistrationController(mock(ReturnRegistrationPublicService.class), attachments,
                            submissions, resolver, mock(ReturnRegistrationSecurityAuditService.class), verifications,
                            mock(ReturnRegistrationSessionCookieService.class),
                            mock(ReturnRegistrationRateLimitService.class)),
                    new Kuaidi100TrackingWebhookController(new Kuaidi100CallbackService(
                            deliveries, inbox, new LogisticsHashing(), new Kuaidi100Signer()))};
        }

        void verifiedSession() {
            when(verifications.verifyOrReuseStandalone(any(), any(), any(), any()))
                    .thenReturn(new VerifiedSession(SESSION, 5L, null));
        }

    }

}
