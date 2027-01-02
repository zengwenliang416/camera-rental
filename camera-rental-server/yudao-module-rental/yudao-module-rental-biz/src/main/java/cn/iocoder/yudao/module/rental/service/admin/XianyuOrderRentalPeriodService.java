package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRentalPeriodUpdateReqVO;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRentalPeriodUpdateRespVO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceAssignmentDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOrderItemDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderRemarkHistoryDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderRentalPeriodEntryDO;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceAssignmentMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderItemMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderRemarkHistoryMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderRentalPeriodEntryMapper;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderPersistenceServiceImpl;
import cn.iocoder.yudao.module.rental.service.SellerRemarkDigest;
import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriod;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderEligibilityPolicy;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderReconciliationResult;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderReconciliationService;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalManualPlanRejectedException;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalPlanOrigin;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalRemarkPlanChangeClassifier;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalRemarkPlanChangeType;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalRemarkPlanUpdate;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalScheduleConflict;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_ORDER_NOT_EXISTS;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_BUSY;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_DATE_INVALID;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_DEVICE_RETURNED;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_DISPATCHED_START_CHANGED;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_NOT_RENTAL;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_REVIEW_REQUIRED;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_SCHEDULE_CONFLICT;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_SHIP_DATE_NOT_DISPATCH_DATE;

@Service
public class XianyuOrderRentalPeriodService {

    private static final String CONVERSION_STATUS_CONVERTED = "CONVERTED";
    private static final String CONVERSION_STATUS_SKIPPED = "CONFIG_SKIPPED";
    private static final String RENTAL_ORDER_CANCELED = "CANCELED";
    private static final String ASSIGNMENT_DISPATCHED = "DISPATCHED";
    private static final String ASSIGNMENT_DISPATCHED_PENDING_PLAN = "DISPATCHED_PENDING_PLAN";
    private static final DateTimeFormatter CHANGED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Map<String, String> CHANNEL_ORDER_STATES = Map.of(
            "ORDER_REFUNDED", "闲鱼订单已退款",
            "ORDER_CLOSED", "闲鱼订单已关闭",
            "ORDER_NOT_PAID", "闲鱼订单未付款");
    private static final Set<String> SCHEDULE_CONFLICT_REASONS = Set.of(
            "ASSIGNED_SCHEDULE_CONFLICT", "DISPATCHED_EXTENSION_CONFLICT", "DISPATCHED_PENDING_PLAN_CONFLICT");
    private static final Map<String, ErrorCode> FULFILLMENT_REJECTIONS = Map.of(
            "DISPATCHED_PLAN_CHANGE_REVIEW", XIANYU_RENTAL_PERIOD_DISPATCHED_START_CHANGED,
            "FULFILLMENT_ALREADY_RETURNED", XIANYU_RENTAL_PERIOD_DEVICE_RETURNED,
            "MIXED_FULFILLMENT_REVIEW", XIANYU_RENTAL_PERIOD_DEVICE_RETURNED,
            "RETURNED_INSPECTION_FACTS_INCOMPLETE", XIANYU_RENTAL_PERIOD_DEVICE_RETURNED);
    private static final String IMMUTABLE_ORDER_REASON = "ORDER_FULFILLMENT_IMMUTABLE";

    private final TransactionTemplate transactionTemplate;
    private final XianyuOrderMapper xianyuOrderMapper;
    private final XianyuOrderRentalPeriodEntryMapper periodEntryMapper;
    private final XianyuOrderRemarkHistoryMapper remarkHistoryMapper;
    private final RentalOrderMapper rentalOrderMapper;
    private final RentalOrderItemMapper rentalOrderItemMapper;
    private final RentalDeviceAssignmentMapper assignmentMapper;
    private final RentalDeviceMapper deviceMapper;
    private final RentalChannelOrderEligibilityPolicy eligibilityPolicy;
    private final RentalRemarkPlanChangeClassifier changeClassifier;
    private final RentalChannelOrderReconciliationService reconciliationService;
    private final AdminUserApi adminUserApi;

    public XianyuOrderRentalPeriodService(PlatformTransactionManager transactionManager,
                                          XianyuOrderMapper xianyuOrderMapper,
                                          XianyuOrderRentalPeriodEntryMapper periodEntryMapper,
                                          XianyuOrderRemarkHistoryMapper remarkHistoryMapper,
                                          RentalOrderMapper rentalOrderMapper,
                                          RentalOrderItemMapper rentalOrderItemMapper,
                                          RentalDeviceAssignmentMapper assignmentMapper,
                                          RentalDeviceMapper deviceMapper,
                                          RentalChannelOrderEligibilityPolicy eligibilityPolicy,
                                          RentalRemarkPlanChangeClassifier changeClassifier,
                                          RentalChannelOrderReconciliationService reconciliationService,
                                          AdminUserApi adminUserApi) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.xianyuOrderMapper = xianyuOrderMapper;
        this.periodEntryMapper = periodEntryMapper;
        this.remarkHistoryMapper = remarkHistoryMapper;
        this.rentalOrderMapper = rentalOrderMapper;
        this.rentalOrderItemMapper = rentalOrderItemMapper;
        this.assignmentMapper = assignmentMapper;
        this.deviceMapper = deviceMapper;
        this.eligibilityPolicy = eligibilityPolicy;
        this.changeClassifier = changeClassifier;
        this.reconciliationService = reconciliationService;
        this.adminUserApi = adminUserApi;
    }

    public XianyuOrderRentalPeriodUpdateRespVO updateRentalPeriod(XianyuOrderRentalPeriodUpdateReqVO reqVO) {
        try {
            return transactionTemplate.execute(status -> save(reqVO));
        } catch (PessimisticLockingFailureException busy) {
            throw exception(XIANYU_RENTAL_PERIOD_BUSY);
        }
    }

    private XianyuOrderRentalPeriodUpdateRespVO save(XianyuOrderRentalPeriodUpdateReqVO reqVO) {
        XianyuOrderDO source = xianyuOrderMapper.selectByIdForUpdate(reqVO.getChannelOrderId());
        if (source == null) {
            throw exception(XIANYU_ORDER_NOT_EXISTS);
        }
        if (CONVERSION_STATUS_SKIPPED.equals(source.getConversionStatus())) {
            throw exception(XIANYU_RENTAL_PERIOD_NOT_RENTAL);
        }
        String ineligibleReason = eligibilityPolicy.ineligibleReason(source);
        if (ineligibleReason != null) {
            throw ineligible(ineligibleReason);
        }
        requireRentalOrderOpen(source);
        requireDateOrder(reqVO, XianyuOrderPersistenceServiceImpl.referenceDate(
                source.getOrderTime(), source.getSourceCreatedAt()));
        XianyuOrderRentalPeriodEntryDO latestEntry = periodEntryMapper.selectLatestByXianyuOrderId(source.getId());
        requireUnchangedSinceOpened(reqVO, source, latestEntry);
        requireNoManualSaveSinceOpened(reqVO, source, latestEntry);
        List<RentalDeviceAssignmentDO> assignments = source.getRentalOrderId() == null
                ? List.of() : assignmentMapper.selectActiveListByRentalOrderId(source.getRentalOrderId());
        if (assignments.stream().anyMatch(value -> value.getReturnedAt() != null)) {
            throw exception(XIANYU_RENTAL_PERIOD_DEVICE_RETURNED);
        }
        requireDispatchDayForPendingPlan(reqVO, source, assignments);

        SellerRemarkRentalPeriod previous = internalPlan(source);
        SellerRemarkRentalPeriod candidate = SellerRemarkRentalPeriod.success(
                RentalPlanOrigin.MANUAL_PLAN_VERSION,
                reqVO.getReceiveDate().plusDays(1),
                reqVO.getReturnDate(),
                reqVO.getShipDate(),
                reqVO.getReceiveDate(),
                reqVO.getReturnDate());
        RentalRemarkPlanChangeType changeType = changeClassifier.classify(null, previous, candidate);
        RentalChannelOrderReconciliationResult result;
        try {
            result = reconciliationService.reconcile(
                    source.getId(), RentalRemarkPlanUpdate.manual(previous, candidate, changeType));
        } catch (RentalManualPlanRejectedException rejected) {
            throw fulfillmentRejection(rejected, candidate);
        }
        if (!CONVERSION_STATUS_CONVERTED.equals(result.status())) {
            throw reconciliationRejection(result);
        }
        boolean earlyReturnRecorded = changeType == RentalRemarkPlanChangeType.EARLY_RETURN
                && assignments.stream().anyMatch(value -> ASSIGNMENT_DISPATCHED.equals(value.getStatus()))
                && candidate.returnDate().equals(
                        rentalOrderMapper.selectById(result.rentalOrderId()).getExpectedSendBackDate());
        if (!result.planApplied() && !earlyReturnRecorded) {
            throw exception(XIANYU_RENTAL_PERIOD_NOT_RENTAL);
        }
        boolean occupancyHeldUntilReturn = !result.planApplied();
        xianyuOrderMapper.updateManualPlanById(source.getId(),
                candidate.billableStartDate(),
                candidate.billableEndDate(),
                candidate.shipDate(),
                candidate.receiveDate(),
                candidate.returnDate());
        periodEntryMapper.insert(XianyuOrderRentalPeriodEntryDO.builder()
                .xianyuOrderId(source.getId())
                .rentalOrderId(result.rentalOrderId())
                .shipDate(candidate.shipDate())
                .receiveDate(candidate.receiveDate())
                .returnDate(candidate.returnDate())
                .billableStartDate(candidate.billableStartDate())
                .billableEndDate(candidate.billableEndDate())
                .changeType(changeType.name())
                .sellerRemarkSha256(SellerRemarkDigest.of(source.getSellerRemark()))
                .build());
        return savedPlan(source.getId(), result.rentalOrderId(), changeType, occupancyHeldUntilReturn);
    }

    private void requireRentalOrderOpen(XianyuOrderDO source) {
        RentalOrderDO rentalOrder = source.getRentalOrderId() == null
                ? null : rentalOrderMapper.selectByIdForUpdate(source.getRentalOrderId());
        if (rentalOrder == null) {
            return;
        }
        if (RENTAL_ORDER_CANCELED.equals(rentalOrder.getStatus())) {
            throw exception(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID, "内部订单已取消");
        }
        if (rentalOrder.getSettledAt() != null) {
            throw exception(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID, "内部订单已结算");
        }
    }

    private static void requireDateOrder(XianyuOrderRentalPeriodUpdateReqVO reqVO, LocalDate orderDate) {
        LocalDate ship = reqVO.getShipDate();
        LocalDate receive = reqVO.getReceiveDate();
        LocalDate returned = reqVO.getReturnDate();
        String violation;
        if (orderDate == null) {
            violation = "订单没有下单时间，无法核对日期";
        } else if (ship.isBefore(orderDate)) {
            violation = "发货日 " + ship + " 早于下单日 " + orderDate;
        } else if (receive.isBefore(ship)) {
            violation = "收货日 " + receive + " 早于发货日 " + ship;
        } else if (!returned.isAfter(receive)) {
            violation = "发回日 " + returned + " 要晚于收货日 " + receive;
        } else if (returned.isAfter(orderDate.plusYears(1))) {
            violation = "发回日 " + returned + " 超过了下单日 " + orderDate + " 后一年";
        } else {
            return;
        }
        throw exception(XIANYU_RENTAL_PERIOD_DATE_INVALID, violation);
    }

    private void requireUnchangedSinceOpened(XianyuOrderRentalPeriodUpdateReqVO reqVO, XianyuOrderDO source,
                                             XianyuOrderRentalPeriodEntryDO latestEntry) {
        if (Objects.equals(reqVO.getExpectedShipDate(), source.getShipDate())
                && Objects.equals(reqVO.getExpectedReceiveDate(), source.getReceiveDate())
                && Objects.equals(reqVO.getExpectedReturnDate(), source.getReturnDate())) {
            return;
        }
        throw exception(XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED, lastChange(source, latestEntry));
    }

    private void requireNoManualSaveSinceOpened(XianyuOrderRentalPeriodUpdateReqVO reqVO, XianyuOrderDO source,
                                                XianyuOrderRentalPeriodEntryDO latestEntry) {
        if (Objects.equals(reqVO.getExpectedManualPeriodEntryId(), latestEntry == null ? null : latestEntry.getId())) {
            return;
        }
        throw exception(XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED, lastChange(source, latestEntry));
    }

    private String lastChange(XianyuOrderDO source, XianyuOrderRentalPeriodEntryDO entry) {
        if (RentalPlanOrigin.MANUAL.name().equals(source.getRentalPeriodSource())) {
            Long creatorId = Long.valueOf(entry.getCreator());
            AdminUserRespDTO creator = adminUserApi.getUserMap(List.of(creatorId)).get(creatorId);
            return (creator == null ? entry.getCreator() : creator.getNickname())
                    + " 于 " + entry.getCreateTime().format(CHANGED_AT) + " 手工保存";
        }
        XianyuOrderRemarkHistoryDO remark =
                remarkHistoryMapper.selectLatestEffectiveByOrderIdForUpdate(source.getId());
        return remark == null ? "闲鱼备注更新"
                : "闲鱼备注于 " + remark.getCreateTime().format(CHANGED_AT) + " 更新";
    }

    private static void requireDispatchDayForPendingPlan(XianyuOrderRentalPeriodUpdateReqVO reqVO,
                                                         XianyuOrderDO source,
                                                         List<RentalDeviceAssignmentDO> assignments) {
        if (assignments.stream().noneMatch(value -> ASSIGNMENT_DISPATCHED_PENDING_PLAN.equals(value.getStatus()))) {
            return;
        }
        LocalDate dispatchDay = source.getConsignTime() == null ? null : source.getConsignTime().toLocalDate();
        if (!reqVO.getShipDate().equals(dispatchDay)) {
            throw exception(XIANYU_RENTAL_PERIOD_SHIP_DATE_NOT_DISPATCH_DATE,
                    dispatchDay == null ? "闲鱼没有出库时间" : dispatchDay.toString());
        }
    }

    private SellerRemarkRentalPeriod internalPlan(XianyuOrderDO source) {
        RentalOrderItemDO item = source.getRentalOrderId() == null ? null
                : rentalOrderItemMapper.selectListByRentalOrderIds(List.of(source.getRentalOrderId())).stream()
                .min(Comparator.comparing(RentalOrderItemDO::getId))
                .orElse(null);
        if (item == null || item.getBillableStartDate() == null || item.getBillableEndDate() == null
                || item.getOccupyStartDate() == null || item.getOccupyEndDateExclusive() == null) {
            return null;
        }
        return SellerRemarkRentalPeriod.success(
                source.getRemarkParseVersion(),
                item.getBillableStartDate(),
                item.getBillableEndDate(),
                item.getOccupyStartDate(),
                source.getReceiveDate() == null ? item.getBillableStartDate().minusDays(1) : source.getReceiveDate(),
                item.getOccupyEndDateExclusive().minusDays(1));
    }

    private ServiceException fulfillmentRejection(RentalManualPlanRejectedException rejected,
                                                  SellerRemarkRentalPeriod candidate) {
        String reasonCode = rejected.getReasonCode();
        if (SCHEDULE_CONFLICT_REASONS.contains(reasonCode)) {
            return scheduleConflict(rejected.getConflict(), candidate);
        }
        if (IMMUTABLE_ORDER_REASON.equals(reasonCode)) {
            return exception(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID, "内部订单已取消或已结算");
        }
        ErrorCode errorCode = FULFILLMENT_REJECTIONS.get(reasonCode);
        return errorCode == null
                ? exception(XIANYU_RENTAL_PERIOD_REVIEW_REQUIRED, reasonCode) : exception(errorCode);
    }

    private ServiceException scheduleConflict(RentalScheduleConflict conflict, SellerRemarkRentalPeriod candidate) {
        String deviceNo = deviceMapper.selectById(conflict.deviceId()).getDeviceNo();
        RentalOrderDO otherOrder = conflict.rentalOrderId() == null
                ? null : rentalOrderMapper.selectById(conflict.rentalOrderId());
        LocalDate overlapStart = latest(candidate.occupyStartDate(), conflict.occupyStartDate());
        LocalDate overlapEnd = earliest(candidate.occupyEndDateExclusive(), conflict.occupyEndDateExclusive())
                .minusDays(1);
        return exception(XIANYU_RENTAL_PERIOD_SCHEDULE_CONFLICT, deviceNo, overlapStart, overlapEnd,
                otherOrder == null ? "非订单的占用" : "订单 " + otherOrder.getOrderNo() + " 的占用");
    }

    private static ServiceException reconciliationRejection(RentalChannelOrderReconciliationResult result) {
        return switch (result.status()) {
            case CONVERSION_STATUS_SKIPPED -> exception(XIANYU_RENTAL_PERIOD_NOT_RENTAL);
            case "INELIGIBLE" -> ineligible(result.reasonCode());
            default -> exception(XIANYU_RENTAL_PERIOD_REVIEW_REQUIRED, result.reasonCode());
        };
    }

    private static ServiceException ineligible(String reasonCode) {
        String state = CHANNEL_ORDER_STATES.get(reasonCode);
        return state == null
                ? exception(XIANYU_RENTAL_PERIOD_REVIEW_REQUIRED, reasonCode)
                : exception(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID, state);
    }

    private XianyuOrderRentalPeriodUpdateRespVO savedPlan(Long channelOrderId, Long rentalOrderId,
                                                          RentalRemarkPlanChangeType changeType,
                                                          boolean occupancyHeldUntilReturn) {
        XianyuOrderDO source = xianyuOrderMapper.selectById(channelOrderId);
        RentalOrderDO rentalOrder = rentalOrderMapper.selectById(rentalOrderId);
        XianyuOrderRentalPeriodUpdateRespVO resp = new XianyuOrderRentalPeriodUpdateRespVO();
        resp.setChannelOrderId(source.getId());
        resp.setRentalOrderId(rentalOrder.getId());
        resp.setPreparationStatus(rentalOrder.getPreparationStatus());
        resp.setPreparationReasonCode(rentalOrder.getPreparationReasonCode());
        resp.setRentalPeriodSource(source.getRentalPeriodSource());
        resp.setChangeType(changeType.name());
        resp.setBillableStartDate(rentalOrder.getBillableStartDate());
        resp.setBillableEndDate(rentalOrder.getBillableEndDate());
        resp.setOccupyStartDate(rentalOrder.getOccupyStartDate());
        resp.setOccupyEndDateExclusive(rentalOrder.getOccupyEndDateExclusive());
        resp.setExpectedSendBackDate(rentalOrder.getExpectedSendBackDate());
        resp.setOccupancyHeldUntilReturn(occupancyHeldUntilReturn);
        return resp;
    }

    private static LocalDate latest(LocalDate first, LocalDate second) {
        return first.isAfter(second) ? first : second;
    }

    private static LocalDate earliest(LocalDate first, LocalDate second) {
        return first.isBefore(second) ? first : second;
    }

}
