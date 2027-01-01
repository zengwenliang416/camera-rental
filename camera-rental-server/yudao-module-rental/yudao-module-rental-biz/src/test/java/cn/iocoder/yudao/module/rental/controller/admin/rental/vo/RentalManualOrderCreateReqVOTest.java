package cn.iocoder.yudao.module.rental.controller.admin.rental.vo;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class RentalManualOrderCreateReqVOTest {

    private static final int RECEIVER_ADDRESS_COLUMN_LENGTH = 512;
    private static final String TOO_LONG = "收货地址太长，最多约 127 个汉字，或 383 个英文字母、数字";

    private final AES aes = SecureUtil.aes("0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @ParameterizedTest
    @ValueSource(strings = {"假想市虚构区不存在路", "NowhereRoad12Building7", "假想市Nowhere路12号", "虚构路7号🏠", "😀🏠"})
    void addressIsAcceptedExactlyWhenItsCiphertextFitsTheColumn(String pattern) {
        for (int characters = 1; characters <= 512; characters++) {
            String address = repeated(pattern, characters);
            boolean fits = aes.encryptBase64(address).length() <= RECEIVER_ADDRESS_COLUMN_LENGTH;
            assertThat(problemsWith(address)).as("%d characters of %s", characters, pattern)
                    .isEqualTo(fits ? Set.of() : Set.of(TOO_LONG));
        }
    }

    @Test
    void spacesAroundTheAddressDoNotCountBecauseTheyAreNotStored() {
        String spaces = " ".repeat(100);

        assertThat(problemsWith(spaces + repeated("假想市虚构区", 127) + spaces)).isEmpty();
        assertThat(problemsWith(spaces + repeated("假想市虚构区", 128) + spaces)).containsExactly(TOO_LONG);
    }

    @Test
    void addressLongerThanTheRequestAllowsGetsTheSameMessage() {
        assertThat(problemsWith("假".repeat(350_000))).containsExactly(TOO_LONG);
    }

    @Test
    void orderWithoutAnAddressIsAccepted() {
        assertThat(problemsWith(null)).isEmpty();
        assertThat(problemsWith("  ")).isEmpty();
    }

    private Set<String> problemsWith(String address) {
        RentalManualOrderCreateReqVO.Delivery delivery = new RentalManualOrderCreateReqVO.Delivery();
        delivery.setMethod("EXPRESS");
        delivery.setReceiverAddress(address);
        return validator.validate(delivery).stream().map(ConstraintViolation::getMessage).collect(Collectors.toSet());
    }

    private static String repeated(String pattern, int characters) {
        int[] codePoints = pattern.codePoints().toArray();
        StringBuilder address = new StringBuilder();
        for (int i = 0; i < characters; i++) {
            address.appendCodePoint(codePoints[i % codePoints.length]);
        }
        return address.toString();
    }

}
