package cn.iocoder.yudao.module.rental.service;

import java.util.Optional;

public record SellerRemarkResolveResult(SellerRemarkResolution resolution,
                                        Optional<SellerRemarkAiAttempt> newAttempt) {

    static SellerRemarkResolveResult withoutAsking(SellerRemarkResolution resolution) {
        return new SellerRemarkResolveResult(resolution, Optional.empty());
    }

    static SellerRemarkResolveResult asked(SellerRemarkResolution resolution, SellerRemarkAiAttempt attempt) {
        return new SellerRemarkResolveResult(resolution, Optional.of(attempt));
    }

}
