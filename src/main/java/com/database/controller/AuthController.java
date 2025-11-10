package com.database.controller;

import com.database.common.Result;
import com.database.dto.ChangePasswordDTO;
import com.database.dto.LoginDTO;
import com.database.dto.LoginResponseDTO;
import com.database.dto.UserInfoDTO;
import com.database.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    
    private final AuthService authService;
    
    @PostMapping("/login")
    public Result<LoginResponseDTO> login(@Valid @RequestBody LoginDTO loginDTO) {
        LoginResponseDTO response = authService.login(loginDTO);
        return Result.success(response);
    }
    
    @GetMapping("/me")
    public Result<UserInfoDTO> getCurrentUser(HttpServletRequest request) {
        String token = request.getHeader("Authorization");
        UserInfoDTO userInfo = authService.getCurrentUserInfo(token);
        return Result.success(userInfo);
    }
    
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        String token = request.getHeader("Authorization");
        authService.logout(token);
        return Result.success(null);
    }
    
    @PostMapping("/change-password")
    public Result<Void> changePassword(HttpServletRequest request, @Valid @RequestBody ChangePasswordDTO changePasswordDTO) {
        String token = request.getHeader("Authorization");
        authService.changePassword(token, changePasswordDTO);
        return Result.success(null);
    }
}

