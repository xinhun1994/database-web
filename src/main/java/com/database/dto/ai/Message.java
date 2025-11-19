package com.database.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 消息对象
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Message {
    private String role; // system, user, assistant
    private String content;
}

