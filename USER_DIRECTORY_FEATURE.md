# 用户专属目录功能实现说明

## 功能概述
实现了用户注册成功后自动创建用户专属目录的功能，用于存储用户上传的VR全景图和VR视频。

## 实现细节

### 1. 目录创建逻辑（AuthService.java）

#### 触发时机
- 用户注册信息校验通过
- 数据库成功写入新用户数据后
- 自动执行，无需用户手动操作
- 不影响注册成功后的页面跳转流程

#### 创建规则
- 在项目根目录下的 `VRphoto` 文件夹中创建用户同名目录
- 在项目根目录下的 `VRvideo` 文件夹中创建用户同名目录
- 例如：用户名 `zhangsan` → 创建 `VRphoto/zhangsan` 和 `VRvideo/zhangsan`

#### 目录已存在处理
- 检查目录是否已存在
- 如果存在，跳过创建，记录日志标记目录已存在
- 不抛出错误，不影响注册流程

#### 错误处理
- 目录创建失败（权限不足、路径非法等）时：
  - 记录错误日志，方便后续排查
  - 不中断注册流程，用户注册仍然成功
  - 后续上传时会重新尝试创建目录

#### 安全验证
- 验证用户名合法性，防止路径遍历攻击
- 只允许字母、数字、中文、下划线、连字符
- 拒绝包含 `/`、`\`、`..` 等特殊字符的用户名

### 2. 文件上传逻辑（UploadController.java）

#### VR全景图上传
- 获取当前登录用户（通过 HttpSession）
- 验证用户登录状态
- 文件保存到 `VRphoto/{username}/` 目录
- 使用UUID生成唯一文件名
- 返回访问路径 `/VRphoto/{username}/{filename}`

#### VR视频上传
- 获取当前登录用户（通过 HttpSession）
- 验证用户登录状态
- 文件保存到 `VRvideo/{username}/` 目录
- 使用UUID生成唯一文件名
- 返回访问路径 `/VRvideo/{username}/{filename}`

#### 未登录处理
- 检查 session 中是否有 `username` 属性
- 未登录返回 401 错误码和提示信息
- 阻止未登录用户上传文件

## 代码修改位置

### AuthService.java
- `createUserDirectories()` 方法：修改路径为项目根目录下的 VRphoto 和 VRvideo
- 使用 `Paths.get("VRphoto", username)` 和 `Paths.get("VRvideo", username)`
- 保持原有的目录创建、权限设置、错误处理逻辑

### UploadController.java
- 添加 `jakarta.servlet.http.HttpSession` 导入
- `uploadImage()` 方法：添加 HttpSession 参数，使用用户专属目录
- `uploadVideo()` 方法：添加 HttpSession 参数，使用用户专属目录
- 增加用户登录状态验证
- 增加详细的日志记录

## 目录结构示例

```
VR-Panorama/
├── VRphoto/
│   ├── zhangsan/
│   │   ├── uuid1.jpg
│   │   ├── uuid2.png
│   ├── lisi/
│   │   ├── uuid3.jpg
│   │   ├── uuid4.png
├── VRvideo/
│   ├── zhangsan/
│   │   ├── uuid5.mp4
│   │   ├── uuid6.avi
│   ├── lisi/
│   │   ├── uuid7.mp4
│   │   ├── uuid8.avi
```

## 优势

1. **用户隔离**：每个用户的文件存储在独立目录，避免资源混淆
2. **自动创建**：注册时自动创建，无需手动干预
3. **容错机制**：目录创建失败不影响注册，后续上传会重新尝试
4. **安全验证**：防止路径遍历攻击，确保系统安全
5. **详细日志**：完整记录创建和上传过程，便于问题排查

## 测试建议

1. 注册新用户，检查 VRphoto 和 VRvideo 下是否创建同名目录
2. 使用新用户登录，上传VR全景图，检查文件是否保存在正确目录
3. 使用新用户登录，上传VR视频，检查文件是否保存在正确目录
4. 尝试未登录上传，验证是否被正确拦截
5. 检查日志输出，确认所有操作都有详细记录

## 注意事项

1. 确保 VRphoto 和 VRvideo 目录在项目启动时存在
2. 确保应用有足够的文件系统读写权限
3. Windows 系统不支持 POSIX 权限设置，使用系统默认权限
4. 用户名验证规则可根据实际需求调整