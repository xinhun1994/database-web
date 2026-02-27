package com.database.controller;

import com.database.common.Result;
import com.database.service.TransmitCryptoService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 传输加密：对外提供公钥，供前端加密敏感请求体。
 */
@RestController
@RequestMapping("/api/crypto")
@RequiredArgsConstructor
public class CryptoController {

    private final TransmitCryptoService transmitCryptoService;

    @GetMapping("/public-key")
    public Result<Map<String, Object>> getPublicKey() {
        Map<String, Object> data = new HashMap<>();
        data.put("publicKeyPem", transmitCryptoService.getPublicKeyPem());
        data.put("enabled", transmitCryptoService.isEncryptionEnabled());
        return Result.success(data);
    }
}
