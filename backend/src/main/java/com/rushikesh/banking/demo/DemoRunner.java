package com.rushikesh.banking.demo;

import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.service.TransactionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

@Component
@Profile("demo")
public class DemoRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoRunner.class);

    private final TransactionService service;

    public DemoRunner(TransactionService service) {
        this.service = service;
    }

    @Override
    public void run(String... args) {
        String run = UUID.randomUUID().toString().substring(0, 8);

        show("deposit 500 into ACC1001",
                service.process(TransactionRequest.deposit("DEMO-" + run + "-1", "ACC1001", new BigDecimal("500.00"))));
        show("withdraw 200 from ACC1001",
                service.process(TransactionRequest.withdrawal("DEMO-" + run + "-2", "ACC1001", new BigDecimal("200.00"))));
        show("transfer 1000 ACC1001 -> ACC1002",
                service.process(TransactionRequest.transfer("DEMO-" + run + "-3", "ACC1001", "ACC1002", new BigDecimal("1000.00"))));
        show("withdraw 999999999 from ACC1001 (insufficient)",
                service.process(TransactionRequest.withdrawal("DEMO-" + run + "-4", "ACC1001", new BigDecimal("999999999"))));
        show("deposit into ACC1025 (inactive)",
                service.process(TransactionRequest.deposit("DEMO-" + run + "-5", "ACC1025", new BigDecimal("10"))));
        show("deposit into ACC9999 (unknown)",
                service.process(TransactionRequest.deposit("DEMO-" + run + "-6", "ACC9999", new BigDecimal("10"))));
        show("deposit -5 (invalid amount)",
                service.process(TransactionRequest.deposit("DEMO-" + run + "-7", "ACC1001", new BigDecimal("-5"))));
        show("repeat of DEMO-" + run + "-1 (duplicate)",
                service.process(TransactionRequest.deposit("DEMO-" + run + "-1", "ACC1001", new BigDecimal("500.00"))));
    }

    private void show(String what, TransactionResult r) {
        log.info("{} -> {} {} duplicate={} {}", what, r.status(), r.reasonCode(), r.duplicate(), r.message());
    }
}
