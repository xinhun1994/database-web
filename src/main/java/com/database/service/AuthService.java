package com.database.service;

import com.database.dto.ChangePasswordDTO;
import com.database.dto.LoginDTO;
import com.database.dto.LoginResponseDTO;
import com.database.dto.UserInfoDTO;

public interface AuthService {
    LoginResponseDTO login(LoginDTO loginDTO);
    
    UserInfoDTO getCurrentUserInfo(String token);
    
    void logout(String token);
    
    void changePassword(String token, ChangePasswordDTO changePasswordDTO);
}

