package cn.iocoder.yudao.module.rental.service;

import cn.hutool.crypto.digest.DigestUtil;

public final class SellerRemarkDigest {

    private SellerRemarkDigest() {
    }

    public static String of(String sellerRemark) {
        return DigestUtil.sha256Hex(sellerRemark == null ? "" : sellerRemark);
    }

}
