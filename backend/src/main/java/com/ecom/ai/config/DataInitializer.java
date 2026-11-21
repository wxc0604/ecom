package com.ecom.ai.config;

import com.ecom.ai.entity.User;
import com.ecom.ai.entity.UserAddress;
import com.ecom.ai.mapper.UserAddressMapper;
import com.ecom.ai.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 初始化演示账号，保证历史订单（user_id=1001）仍然能查到。
 * 账号：13800138000 / 123456
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private static final long DEMO_USER_ID = 1001L;

    private final UserMapper userMapper;
    private final UserAddressMapper addressMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (userMapper.selectById(DEMO_USER_ID) != null) {
            return;
        }

        User user = new User();
        user.setId(DEMO_USER_ID);
        user.setPhone("13800138000");
        user.setNickname("演示用户");
        user.setPasswordHash(passwordEncoder.encode("123456"));
        user.setLevel("SILVER");
        user.setPoints(1200);
        user.setStatus(1);
        userMapper.insert(user);

        UserAddress address = new UserAddress();
        address.setUserId(DEMO_USER_ID);
        address.setReceiver("张三");
        address.setPhone("13800138000");
        address.setProvince("重庆市");
        address.setCity("重庆市");
        address.setDistrict("渝北区");
        address.setDetail("龙溪街道某某路 88 号");
        address.setIsDefault(1);
        addressMapper.insert(address);

        log.info("已创建演示账号 13800138000 / 123456（用户ID 1001）");
    }
}
