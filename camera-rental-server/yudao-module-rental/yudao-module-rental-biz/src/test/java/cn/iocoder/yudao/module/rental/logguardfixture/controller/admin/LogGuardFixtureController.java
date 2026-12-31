package cn.iocoder.yudao.module.rental.logguardfixture.controller.admin;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/rental/log-guard-fixture")
public class LogGuardFixtureController {

    @PostMapping("/order")
    public Long create(@RequestBody FixtureOrder order) {
        return 1L;
    }

    public record FixtureOrder(Long deviceId, String customerMobile) {
    }

}
