package com.bite.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.bite.common.constant.Constants;
import com.bite.common.utils.*;
import com.bite.user.api.pojo.UserInfoRegisterRequest;
import com.bite.user.api.pojo.UserInfoRequest;
import com.bite.user.api.pojo.UserInfoResponse;
import com.bite.user.api.pojo.UserLoginResponse;
import com.bite.blog.api.BlogServiceApi;
import com.bite.blog.api.pojo.BlogInfoResponse;
import com.bite.common.exception.BlogException;
import com.bite.common.pojo.Result;
import com.bite.user.convert.BeanConvert;
import com.bite.user.dataobject.UserInfo;
import com.bite.user.mapper.UserInfoMapper;
import com.bite.user.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
@Slf4j
@Service
public class UserServiceImpl implements UserService {
    private static final String USER_PREFIX = "user";
    private static final long EXPIRE_TIME = 30 * 60L;
    @Autowired
    private UserInfoMapper userInfoMapper;
    @Autowired
    private BlogServiceApi blogServiceApi;

    @Autowired
    private Redis redis;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Override
    public UserLoginResponse login(UserInfoRequest user) {
        //验证账号密码是否正确
        UserInfo userInfo = selectUserInfoByName(user.getUserName());
        if (userInfo==null || userInfo.getId()==null){
            throw new BlogException("用户不存在");
        }
//        if (!user.getPassword().equals(userInfo.getPassword())){
//            throw new BlogException("用户密码不正确");
//        }
        if (!SecurityUtil.verify(user.getPassword(),userInfo.getPassword())){
            throw new BlogException("用户密码不正确");
        }
        //账号密码正确的逻辑
        Map<String,Object> claims = new HashMap<>();
        claims.put("id", userInfo.getId());
        claims.put("name", userInfo.getUserName());

        String jwt = JWTUtils.genJwt(claims);
        return new UserLoginResponse(userInfo.getId(), jwt);
    }

    @Override
    public UserInfoResponse getUserInfo(Integer userId) {
        UserInfoResponse userInfoResponse = new UserInfoResponse();
        UserInfo userInfo = selectUserInfoById(userId);
        BeanUtils.copyProperties(userInfo, userInfoResponse);
        return userInfoResponse;
    }

    @Override
    public UserInfoResponse selectAuthorInfoByBlogId(Integer blogId) {
        UserInfoResponse userInfoResponse = new UserInfoResponse();
        //远程调用
        //1. 根据博客ID, 获取作者ID
       Result<BlogInfoResponse> blogDeatail = blogServiceApi.getBlogDeatail(blogId);
        //2. 根据作者ID, 获取作者信息
        if (blogDeatail == null || blogDeatail.getData() == null){
            throw new BlogException("博客不存在");
        }
        UserInfo userInfo = selectUserInfoById(blogDeatail.getData().getUserId());
        BeanUtils.copyProperties(userInfo, userInfoResponse);
        return userInfoResponse;
    }

    @Override
    public Integer register(UserInfoRegisterRequest registerRequest) {
        //校验参数
        checkUserInfo(registerRequest);
        //用户注册: 插入数据库
        UserInfo userInfo = BeanConvert.convertUserInfoByEncrypt(registerRequest);
        try {
            int result = userInfoMapper.insert(userInfo);
            if (result==1){
                //存储数据到redis中
                //redis 存储失败, 会导致查询时查不到信息, 那么就从数据库中去查询, 此处异常不处理
                redis.set(buildKey(userInfo.getUserName()), JsonUtil.toJson(userInfo), EXPIRE_TIME);
                //发送消息
                userInfo.setPassword("");
                rabbitTemplate.convertAndSend(Constants.USER_EXCHANGE_NAME, "", JsonUtil.toJson(userInfo));
                return userInfo.getId();
            }else {
                throw new BlogException("用户注册失败");
            }
        }catch (Exception e){
            log.error("用户注册失败, e:", e);
            throw new BlogException("用户注册失败");
        }

    }

    private String buildKey(String userName) {
        return redis.buildKey(USER_PREFIX, userName);
    }

    private void checkUserInfo(UserInfoRegisterRequest param) {
        //用户名不能重复
        UserInfo userInfo = selectUserInfoByName(param.getUserName());
        if (userInfo!=null){
            throw new BlogException("用户名已存在");
        }
        //TODO
        //邮箱格式, url格式
        if (!RegexUtil.checkMail(param.getEmail())){
            throw new BlogException("邮箱格式不合法");
        }
        if (!RegexUtil.checkURL(param.getGithubUrl())){
            throw new BlogException("githubUrl格式不合法");
        }
    }

    private UserInfo queryUserInfo(String userName) {
        //先从redis中获取数据, 如果redis中不存在, 从数据库中读取
        String key = buildKey(userName);
        boolean exists = redis.hasKey(key);
        if (exists){
            //从redis中取数据
            log.info("从redis中获取数据, key:{}", key);
            String userJson = redis.get(key);
            UserInfo userInfo = JsonUtil.parseJson(userJson, UserInfo.class);
            return userInfo ==null? selectUserInfoByName(userName): userInfo;
        }else {
            //从数据库中取数据
            log.info("从mysql中获取数据, userName:{}", userName);
            UserInfo userInfo = selectUserInfoByName(userName);
            //把数据库中的数据存储到redis
            redis.set(key, JsonUtil.toJson(userInfo), EXPIRE_TIME);
            return userInfo;
        }
    }


    public UserInfo selectUserInfoByName(String userName) {
        return userInfoMapper.selectOne(new LambdaQueryWrapper<UserInfo>()
                .eq(UserInfo::getUserName, userName).eq(UserInfo::getDeleteFlag, 0));
    }
    private UserInfo selectUserInfoById(Integer userId) {
        return userInfoMapper.selectOne(new LambdaQueryWrapper<UserInfo>()
                .eq(UserInfo::getId, userId).eq(UserInfo::getDeleteFlag, 0));
    }


}



//
// 声明这个用户服务实现类所在的包。
//package com.bite.user.service.impl;
//
// 导入 MyBatis-Plus 的查询条件构造器。
//import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
// 导入博客服务的 Feign 接口。，用户服务需要获取博客数据时，可以通过 Feign 接口调用博客服务，而不需要自己编写 HTTP 请求
//import com.bite.blog.api.BlogServiceApi;
// 导入博客详情的响应类型。
//import com.bite.blog.api.pojo.BlogInfoResponse;
// 导入项目常量，例如 RabbitMQ 交换机名称。
//import com.bite.common.constant.Constants;
// 导入项目的业务异常类型。
//import com.bite.common.exception.BlogException;
// 导入项目统一的响应包装类型。
//import com.bite.common.pojo.Result;
// 导入 JWT 工具，用于生成登录令牌。
//import com.bite.common.utils.JWTUtils;
// 导入 JSON 工具，用于在 Java 对象和 JSON 字符串之间转换。
//import com.bite.common.utils.JsonUtil;
// 导入 Redis 工具，用于读写用户缓存。
//import com.bite.common.utils.Redis;
// 导入正则工具，用于检查邮箱和网址格式。
//import com.bite.common.utils.RegexUtil;
// 导入密码工具，用于检查登录密码。
//import com.bite.common.utils.SecurityUtil;
// 导入注册请求的参数类型。
//import com.bite.user.api.pojo.UserInfoRegisterRequest;
// 导入登录请求的参数类型。
//import com.bite.user.api.pojo.UserInfoRequest;
// 导入查询用户信息时返回的类型。
//import com.bite.user.api.pojo.UserInfoResponse;
// 导入登录成功时返回的类型。
//import com.bite.user.api.pojo.UserLoginResponse;
// 导入对象转换工具，把注册请求转成用户实体。
//import com.bite.user.convert.BeanConvert;
// 导入用户实体，对应数据库中的用户记录。
//import com.bite.user.dataobject.UserInfo;
// 导入用于查询和插入用户记录的 Mapper。
//import com.bite.user.mapper.UserInfoMapper;
// 导入当前类要实现的用户服务接口。
//import com.bite.user.service.UserService;
// 导入 Lombok 的日志注解。
//import lombok.extern.slf4j.Slf4j;
// 导入 Spring AMQP 的 RabbitMQ 操作工具。
//import org.springframework.amqp.rabbit.core.RabbitTemplate;
// 导入 Spring 的对象属性复制工具。
//import org.springframework.beans.BeanUtils;
// 导入 Spring 的自动注入注解。
//import org.springframework.beans.factory.annotation.Autowired;
// 导入 Spring 的服务组件注解。
//import org.springframework.stereotype.Service;
// 导入 HashMap，用来存放准备写入 JWT 的用户信息。
//import java.util.HashMap;
// 导入 Map 接口，用键值对表示 JWT 里的数据。
//import java.util.Map;
//
// 让 Lombok 生成 log，供这个类记录日志。
//@Slf4j
// 把这个类注册成 Spring 管理的服务组件。
//@Service
// 实现 UserService 接口，提供登录、注册和查询用户的具体逻辑。
//public class UserServiceImpl implements UserService {
//
//    // 定义用户缓存键的前缀，例如用户名是 bite 时，键是 user:bite。
//    private static final String USER_PREFIX = "user";
//
//    // Redis 工具方法以秒为单位，这里设置为 30 分钟。
//    private static final long EXPIRE_TIME = 30 * 60L;
//
//    // 让 Spring 注入 UserInfoMapper 对象。
//    @Autowired
//    // 通过这个对象查询和插入数据库里的用户记录。
//    private UserInfoMapper userInfoMapper;
//
//    // 让 Spring 注入 BlogServiceApi 的 Feign 代理对象。
//    @Autowired
//    // 调用这个对象的方法时，Feign 会向博客服务发起请求。
//    private BlogServiceApi blogServiceApi;
//
//    // 让 Spring 注入 Redis 工具对象。
//    @Autowired
//    // 通过这个对象读写用户缓存和拼接缓存键。
//    private Redis redis;
//
//    // 让 Spring 注入 RabbitTemplate 对象。
//    @Autowired
//    // 通过这个对象向 RabbitMQ 发送注册消息。
//    private RabbitTemplate rabbitTemplate;
//
//    // 实现 UserService 接口里的登录方法。
//    @Override
//    // 接收登录请求，登录成功后返回用户 ID 和 JWT。
//    public UserLoginResponse login(UserInfoRequest user) {
//        // 从前端参数中取出用户名，再按用户名查询数据库。
//        UserInfo userInfo = selectUserInfoByName(user.getUserName());
//
//        // 查不到用户，或者查到的用户没有 ID 时，按用户不存在处理。
//        if (userInfo == null || userInfo.getId() == null) {
//            // 抛出业务异常，结束这次登录。
//            throw new BlogException("用户不存在");
//            // 结束用户存在性检查。
//        }
//
//        // 用前端输入的密码和数据库中保存的密码处理结果进行验证。
//        if (!SecurityUtil.verify(user.getPassword(), userInfo.getPassword())) {
//            // 密码校验失败时，结束这次登录。
//            throw new BlogException("用户密码不正确");
//            // 结束密码校验。
//        }
//
//        // 创建一个 Map，用来存放要写到 JWT 里的数据。
//        Map<String, Object> claims = new HashMap<>();
//        // 把用户 ID 放进去，对应的键叫 id。
//        claims.put("id", userInfo.getId());
//        // 把用户名放进去，对应的键叫 name。
//        claims.put("name", userInfo.getUserName());
//
//        // 用这些数据生成一个 JWT 字符串。
//        String jwt = JWTUtils.genJwt(claims);
//        // 把用户 ID 和 JWT 装进登录响应对象，一起返回。
//        return new UserLoginResponse(userInfo.getId(), jwt);
//        // 结束登录方法。
//    }
//
//    // 实现 UserService 接口里的用户信息查询方法。
//    @Override
//    // 接收用户 ID，返回用于接口响应的用户信息。
//    public UserInfoResponse getUserInfo(Integer userId) {
//        // 创建一个专门用于返回给调用方的响应对象。
//        UserInfoResponse userInfoResponse = new UserInfoResponse();
//        // 根据用户 ID 去数据库查用户。
//        UserInfo userInfo = selectUserInfoById(userId);
//        // 把用户实体中名称相同且类型兼容的属性复制到响应对象。
//        BeanUtils.copyProperties(userInfo, userInfoResponse);
//        // 返回填好数据的响应对象。
//        return userInfoResponse;
//        // 结束按用户 ID 查询的方法。
//    }
//
//    // 实现 UserService 接口里根据博客查询作者的方法。
//    @Override
//    // 接收博客 ID，通过博客服务查到作者 ID，再查作者信息。
//    public UserInfoResponse selectAuthorInfoByBlogId(Integer blogId) {
//        // 创建一个用于返回作者信息的响应对象。
//        UserInfoResponse userInfoResponse = new UserInfoResponse();
//        // 通过 Feign 向博客服务查询这篇博客的详情。
//        Result<BlogInfoResponse> blogDetail = blogServiceApi.getBlogDeatail(blogId);
//
//        // 响应对象或响应里的博客详情为空时，按博客不存在处理。
//        if (blogDetail == null || blogDetail.getData() == null) {
//            // 抛出业务异常，结束这次查询。
//            throw new BlogException("博客不存在");
//            // 结束博客详情检查。
//        }
//
//        // 从博客详情中取出作者的用户 ID，再按该 ID 查询用户。
//        UserInfo userInfo = selectUserInfoById(blogDetail.getData().getUserId());
//        // 把查到的作者属性复制到响应对象。
//        BeanUtils.copyProperties(userInfo, userInfoResponse);
//        // 返回作者信息。
//        return userInfoResponse;
//        // 结束根据博客查询作者的方法。
//    }
//
//    // 实现 UserService 接口里的注册方法。
//    @Override
//    // 接收注册请求，注册成功后返回新用户的 ID。
//    public Integer register(UserInfoRegisterRequest registerRequest) {
//        // 检查用户名是否重复，以及邮箱和 GitHub 地址格式是否正确。
//        checkUserInfo(registerRequest);
//        // 把注册请求转换成用户实体，并在转换时处理密码。
//        UserInfo userInfo = BeanConvert.convertUserInfoByEncrypt(registerRequest);
//
//        // 尝试插入数据库、写缓存和发送注册消息。
//        try {
//            // 把新用户写入数据库，返回实际插入的行数。
//            int result = userInfoMapper.insert(userInfo);
//
//            // 插入一条记录时，继续执行注册成功后的流程。
//            if (result == 1) {
//                // 按用户名生成缓存键，把用户对象转成 JSON 后写入 Redis。
//                redis.set(buildKey(userInfo.getUserName()), JsonUtil.toJson(userInfo), EXPIRE_TIME);
//                // 清空当前 Java 对象里的密码字段，接下来用这个对象生成消息。
//                userInfo.setPassword("");
//                // 把用户 JSON 发到指定的 RabbitMQ 交换机，这里使用空字符串作为路由键。
//                rabbitTemplate.convertAndSend(Constants.USER_EXCHANGE_NAME, "", JsonUtil.toJson(userInfo));
//                // 返回数据库插入后回填到实体对象里的用户 ID。
//                return userInfo.getId();
//                // 插入行数不等于 1 时，进入注册失败分支。
//            } else {
//                // 抛出注册失败的业务异常。
//                throw new BlogException("用户注册失败");
//                // 结束对插入结果的判断。
//            }
//            // 捕获上面的 try 代码块里抛出的异常。
//        } catch (Exception e) {
//            // 记录注册失败及具体异常，方便排查。
//            log.error("用户注册失败, e:", e);
//            // 向调用方返回统一的注册失败异常。
//            throw new BlogException("用户注册失败");
//            // 结束异常处理。
//        }
//        // 结束注册方法。
//    }
//
//    // 根据用户名生成用户缓存使用的键。
//    private String buildKey(String userName) {
//        // 用 Redis 工具拼接前缀和用户名，例如得到 user:bite。
//        return redis.buildKey(USER_PREFIX, userName);
//        // 结束缓存键拼接方法。
//    }
//
//    // 对注册请求进行业务校验，校验失败时抛出异常。
//    private void checkUserInfo(UserInfoRegisterRequest param) {
//        // 根据注册时填写的用户名，到数据库查是否已有这个用户。
//        UserInfo userInfo = selectUserInfoByName(param.getUserName());
//
//        // 查到了用户，说明这个用户名已经被使用。
//        if (userInfo != null) {
//            // 抛出异常，阻止继续注册。
//            throw new BlogException("用户名已存在");
//            // 结束用户名重复检查。
//        }
//
//        // 用 RegexUtil 检查邮箱，前面的 ! 表示格式校验没有通过。
//        if (!RegexUtil.checkMail(param.getEmail())) {
//            // 邮箱格式校验失败时，结束注册。
//            throw new BlogException("邮箱格式不合法");
//            // 结束邮箱检查。
//        }
//
//        // 用 RegexUtil 检查 GitHub 地址是否符合网址格式。
//        if (!RegexUtil.checkURL(param.getGithubUrl())) {
//            // 网址格式校验失败时，结束注册。
//            throw new BlogException("githubUrl格式不合法");
//            // 结束 GitHub 地址检查。
//        }
//        // 结束注册参数校验方法。
//    }
//
//    // 按用户名查用户，优先读 Redis，缓存无法提供结果时再读数据库。
//    private UserInfo queryUserInfo(String userName) {
//        // 生成这位用户对应的缓存键。
//        String key = buildKey(userName);
//        // 检查 Redis 中是否存在这个键。
//        boolean exists = redis.hasKey(key);
//
//        // 缓存键存在时，进入读取缓存的分支。
//        if (exists) {
//            // 记录这次查询走的是 Redis，并输出缓存键。
//            log.info("从redis中获取数据, key:{}", key);
//            // 从 Redis 取出先前存入的用户 JSON 字符串。
//            String userJson = redis.get(key);
//            // 把 JSON 字符串转成 UserInfo，UserInfo.class 指定转换的目标类型。
//            UserInfo userInfo = JsonUtil.parseJson(userJson, UserInfo.class);
//            // 转换结果为空时查数据库，否则直接返回缓存中的用户。
//            return userInfo == null ? selectUserInfoByName(userName) : userInfo;
//            // 缓存键不存在时，进入查询数据库的分支。
//        } else {
//            // 记录这次查询走的是 MySQL，并输出用户名。
//            log.info("从mysql中获取数据, userName:{}", userName);
//            // 根据用户名到数据库查用户。
//            UserInfo userInfo = selectUserInfoByName(userName);
//            // 尝试把查询结果放入 Redis，供后续查询使用。
//            redis.set(key, JsonUtil.toJson(userInfo), EXPIRE_TIME);
//            // 返回数据库的查询结果。
//            return userInfo;
//            // 结束缓存分支判断。
//        }
//        // 结束带缓存的用户查询方法。
//    }
//
//    // 根据用户名查询一条删除标记为 0 的用户记录。
//    public UserInfo selectUserInfoByName(String userName) {
//        // 创建针对 UserInfo 的查询条件，并交给 Mapper 查询。
//        return userInfoMapper.selectOne(new LambdaQueryWrapper<UserInfo>()
//                // 检查用户名是否等于传进来的 userName。
//                .eq(UserInfo::getUserName, userName)
//                // 同时要求删除标记等于 0。
//                .eq(UserInfo::getDeleteFlag, 0));
//        // 结束按用户名查询的方法。
//    }
//
//    // 根据用户 ID 查询一条删除标记为 0 的用户记录。
//    private UserInfo selectUserInfoById(Integer userId) {
//        // 创建针对 UserInfo 的查询条件，并交给 Mapper 查询。
//        return userInfoMapper.selectOne(new LambdaQueryWrapper<UserInfo>()
//                // 检查用户 ID 是否等于传进来的 userId。
//                .eq(UserInfo::getId, userId)
//                // 同时要求删除标记等于 0。
//                .eq(UserInfo::getDeleteFlag, 0));
//        // 结束按用户 ID 查询的方法。
//    }
// 结束 UserServiceImpl 类。
//}