package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ecom.ai.entity.User;
import com.ecom.ai.entity.UserAddress;
import com.ecom.ai.mapper.UserAddressMapper;
import com.ecom.ai.mapper.UserMapper;
import com.ecom.ai.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private static final int CODE_TTL_MS = 5 * 60 * 1000;
    private static final int MAX_ADDRESS = 20;

    private final UserMapper userMapper;
    private final UserAddressMapper addressMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    /** 验证码：手机号 → (验证码, 过期时间)。生产环境应放 Redis */
    private record CodeEntry(String code, long expireAt) {
    }

    private final Map<String, CodeEntry> codes = new ConcurrentHashMap<>();

    // ============ 验证码 ============

    /**
     * 演示环境直接把验证码返回给调用方；生产环境应该只发短信、接口不返回。
     */
    public Map<String, Object> sendCode(String phone) {
        validatePhone(phone);
        String code = String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
        codes.put(phone, new CodeEntry(code, System.currentTimeMillis() + CODE_TTL_MS));
        log.info("发送验证码 phone={} code={}", phone, code);

        return Map.of(
                "phone", phone,
                "code", code,
                "expireSeconds", CODE_TTL_MS / 1000,
                "tips", "演示环境直接返回验证码，生产环境应通过短信下发"
        );
    }

    // ============ 注册 / 登录 ============

    @Transactional
    public Map<String, Object> register(String phone, String code, String password, String nickname) {
        validatePhone(phone);
        verifyCode(phone, code);

        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException("密码至少 6 位");
        }
        Long exists = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
        if (exists != null && exists > 0) {
            throw new IllegalArgumentException("该手机号已注册");
        }

        User user = new User();
        user.setPhone(phone);
        user.setNickname(nickname == null || nickname.isBlank() ? "用户" + phone.substring(7) : nickname);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setLevel("NORMAL");
        user.setPoints(0);
        user.setStatus(1);
        userMapper.insert(user);

        codes.remove(phone);
        log.info("新用户注册成功 id={} phone={}", user.getId(), phone);
        return buildLoginResult(user);
    }

    public Map<String, Object> login(String phone, String password) {
        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
        if (user == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            // 不区分"用户不存在"和"密码错误"，避免被枚举手机号
            throw new IllegalArgumentException("手机号或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new IllegalStateException("账号已被禁用");
        }
        return buildLoginResult(user);
    }

    private Map<String, Object> buildLoginResult(User user) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", jwtUtil.generate(user.getId()));
        result.put("user", user);
        return result;
    }

    private void verifyCode(String phone, String code) {
        CodeEntry entry = codes.get(phone);
        if (entry == null) {
            throw new IllegalArgumentException("请先获取验证码");
        }
        if (System.currentTimeMillis() > entry.expireAt()) {
            codes.remove(phone);
            throw new IllegalArgumentException("验证码已过期");
        }
        if (!entry.code().equals(code)) {
            throw new IllegalArgumentException("验证码错误");
        }
    }

    private void validatePhone(String phone) {
        if (phone == null || !phone.matches("^1[3-9]\\d{9}$")) {
            throw new IllegalArgumentException("手机号格式不正确");
        }
    }

    // ============ 用户信息 ============

    /** 修改昵称 */
    @Transactional
    public User updateNickname(Long userId, String nickname) {
        if (nickname == null || nickname.isBlank()) {
            throw new IllegalArgumentException("昵称不能为空");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        user.setNickname(nickname.trim());
        userMapper.updateById(user);
        return user;
    }

    public User profile(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        return user;
    }

    // ============ 地址簿 ============

    public List<UserAddress> listAddresses(Long userId) {
        return addressMapper.selectList(new LambdaQueryWrapper<UserAddress>()
                .eq(UserAddress::getUserId, userId)
                .orderByDesc(UserAddress::getIsDefault)
                .orderByDesc(UserAddress::getId));
    }

    @Transactional
    public UserAddress addAddress(Long userId, UserAddress address) {
        long count = addressMapper.selectCount(
                new LambdaQueryWrapper<UserAddress>().eq(UserAddress::getUserId, userId));
        if (count >= MAX_ADDRESS) {
            throw new IllegalStateException("最多保存 " + MAX_ADDRESS + " 个收货地址");
        }
        if (address.getReceiver() == null || address.getReceiver().isBlank()) {
            throw new IllegalArgumentException("收件人不能为空");
        }
        if (address.getPhone() == null || !address.getPhone().matches("^1[3-9]\\d{9}$")) {
            throw new IllegalArgumentException("收件人手机号格式不正确");
        }

        address.setId(null);
        address.setUserId(userId);
        // 第一条地址自动设为默认
        if (count == 0 || Integer.valueOf(1).equals(address.getIsDefault())) {
            clearDefault(userId);
            address.setIsDefault(1);
        } else {
            address.setIsDefault(0);
        }
        addressMapper.insert(address);
        return address;
    }

    @Transactional
    public UserAddress updateAddress(Long userId, Long id, UserAddress address) {
        UserAddress exist = requireOwnAddress(userId, id);

        exist.setReceiver(address.getReceiver());
        exist.setPhone(address.getPhone());
        exist.setProvince(address.getProvince());
        exist.setCity(address.getCity());
        exist.setDistrict(address.getDistrict());
        exist.setDetail(address.getDetail());

        if (Integer.valueOf(1).equals(address.getIsDefault())) {
            clearDefault(userId);
            exist.setIsDefault(1);
        }
        addressMapper.updateById(exist);
        return exist;
    }

    @Transactional
    public void deleteAddress(Long userId, Long id) {
        requireOwnAddress(userId, id);
        addressMapper.deleteById(id);
    }

    /** 越权保护：只能操作自己的地址 */
    private UserAddress requireOwnAddress(Long userId, Long id) {
        UserAddress address = addressMapper.selectById(id);
        if (address == null || !address.getUserId().equals(userId)) {
            throw new IllegalArgumentException("地址不存在");
        }
        return address;
    }

    private void clearDefault(Long userId) {
        addressMapper.update(null, new UpdateWrapper<UserAddress>()
                .set("is_default", 0)
                .eq("user_id", userId));
    }
}
