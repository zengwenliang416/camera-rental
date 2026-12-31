package cn.iocoder.yudao.module.rental.logguardfixture.controller.admin;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/rental/log-guard-fixture")
public class LogGuardFixtureController {

    @PostMapping("/order")
    public Long create(@RequestBody FixtureOrder order) {
        return 1L;
    }

    @PostMapping("/photo")
    public Long upload(@RequestPart("customerMobile") String customerMobile, @RequestPart("file") MultipartFile file) {
        return 1L;
    }

    @PostMapping("/{orderId}/note")
    public Long note(@PathVariable Long orderId, @RequestBody FixtureNote note) {
        return 1L;
    }

    public record FixtureOrder(Long deviceId, String customerMobile) {
    }

    public record FixtureNote(String remark) {
    }

}
