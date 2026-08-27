
# VR-Panorama 项目开发规范指南

为保证代码质量、可维护性、安全性与可扩展性，请在开发过程中严格遵循以下规范。

## 一、项目环境配置

- **操作系统**：Windows 11
- **工作区路径**：`E:\CODE\JAVA\VR-Panorama`
- **语言版本**：Java 26
- **作者**：huang
- **注释语言**：中文

## 二、技术栈要求

- **主框架**：Spring Boot 4.1.0
- **构建工具**：Maven
- **核心依赖**：
  - `spring-boot-starter-webmvc` (Spring MVC)
  - `spring-boot-starter-thymeleaf` (模板引擎)
  - `lombok` (代码简化)

## 三、目录结构规范

项目采用标准的 Maven 目录结构，主要代码与静态资源分离：

```text
VR-Panorama
└── src
    ├── main
    │   ├── java
    │   │   └── com
    │   │       └── vrpano
    │   │           └── controller    (控制器层)
    │   └── resources
    │       ├── static              (静态资源 - JS/CSS/图片/上传文件)
    │       │   ├── collections/
    │       │   ├── disciplines/
    │       │   ├── news/
    │       │   ├── projects/
    │       │   ├── static/          (自定义静态资源，如主题 VRpano/assets)
    │       │   └── uploads/         (上传文件，按年份/月份归档)
    │       └── templates            (Thymeleaf 模板文件)
    └── test
        └── java
            └── com
                └── vrpano         (测试代码)
```

> **注意**：`static` 目录下包含大量的归档文件夹（如 `uploads/2012/02`），在 Controller 中处理文件路径时请特别注意兼容性。

## 四、分层架构规范

| 层级        | 职责说明                         | 开发约束与注意事项                                               |
|-------------|----------------------------------|----------------------------------------------------------------|
| **Controller** | 处理 HTTP 请求与响应，定义 API 接口 | 负责请求参数校验 (`@Valid`)；返回 JSON 或 Thymeleaf 模板；不得直接访问数据库 |
| **Service**    | 实现业务逻辑、事务管理与数据校验   | 必须通过 Repository 层访问数据库；返回 DTO 而非 Entity（除非必要） |
| **Repository** | 数据库访问与持久化操作             | 继承 `JpaRepository`；使用 `@EntityGraph` 避免 N+1 查询问题     |
| **Entity**     | 映射数据库表结构                   | 不得直接返回给前端（需转换为 DTO）；包名统一为 `entity`         |

### 接口与实现分离

- 所有业务逻辑通过接口定义（如 `UserService`），具体实现放在 `impl` 子包中。

## 五、安全与性能规范

### 输入校验

- 使用 `@Valid` 与 JSR-303 校验注解（如 `@NotBlank`, `@Size` 等）
  - 注意：Spring Boot 4.x 中校验注解位于 `jakarta.validation.constraints.*`

- 禁止手动拼接 SQL 字符串，防止 SQL 注入攻击。

### 事务管理

- `@Transactional` 注解仅用于 **Service 层**方法。
- 避免在循环中频繁提交事务，影响性能。

## 六、代码风格规范

### 命名规范

| 类型       | 命名方式             | 示例                  |
|------------|----------------------|-----------------------|
| 类名       | UpperCamelCase       | `VRController`        |
| 方法/变量  | lowerCamelCase       | `processRequest()`    |
| 常量       | UPPER_SNAKE_CASE     | `MAX_FILE_SIZE`       |

### 注释规范

- 所有类、方法、字段需添加 **中文 Javadoc** 注释。

### 类型命名规范（阿里巴巴风格）

| 后缀 | 用途说明                     | 示例         |
|------|------------------------------|--------------|
| DTO  | 数据传输对象                 | `UserDTO`    |
| DO   | 数据库实体对象               | `UserDO`     |
| BO   | 业务逻辑封装对象             | `UserBO`     |
| VO   | 视图展示对象                 | `UserVO`     |
| Query| 查询参数封装对象             | `UserQuery`  |

### 实体类简化工具

- 使用 Lombok 注解替代手动编写 getter/setter/构造方法：
  - `@Data`
  - `@NoArgsConstructor`
  - `@AllArgsConstructor`

## 七、扩展性与日志规范

### 接口优先原则

- 所有业务逻辑通过接口定义（如 `UserService`），具体实现放在 `impl` 包中（如 `UserServiceImpl`）。

### 日志记录

- 使用 `@Slf4j` 注解代替 `System.out.println`

## 八、编码原则总结

| 原则       | 说明                                       |
|------------|--------------------------------------------|
| **SOLID**  | 高内聚、低耦合，增强可维护性与可扩展性     |
| **DRY**    | 避免重复代码，提高复用性                   |
| **KISS**   | 保持代码简洁易懂                           |
| **YAGNI**  | 不实现当前不需要的功能                     |
| **OWASP**  | 防范常见安全漏洞，如 SQL 注入、XSS 等      |
