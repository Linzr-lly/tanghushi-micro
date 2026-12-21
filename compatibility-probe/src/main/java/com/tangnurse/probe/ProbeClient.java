package com.tangnurse.probe;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

@FeignClient(name = "probe", url = "http://127.0.0.1:${probe.server.port}")
public interface ProbeClient {

    @GetMapping("/ping")
    PingResponse ping();

    record PingResponse(String status) {
    }
}
