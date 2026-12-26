package cn.iocoder.yudao.module.rental.service;

import cn.hutool.crypto.digest.DigestUtil;

import java.time.LocalDate;

public record SellerRemarkAiQuestion(String remarkSha256, LocalDate referenceDate, String parseVersion,
                                     String model) {

    public static SellerRemarkAiQuestion of(String sellerRemark, LocalDate referenceDate, String parseVersion,
                                            String model) {
        return new SellerRemarkAiQuestion(DigestUtil.sha256Hex(sellerRemark), referenceDate, parseVersion, model);
    }

}
