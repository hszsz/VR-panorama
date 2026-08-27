# VR图片批量上传组件集成说明

## 集成位置

组件已直接集成到 `Upload-VR-Image.html` 页面中，位于页面底部，在项目详情介绍区块下方。

## 文件修改

**修改文件**：`src/main/resources/templates/Upload-VR-Image.html`

**修改内容**：
- 在 `</body>` 标签前添加了VR图片批量上传组件的CSS样式、HTML结构和JavaScript代码
- 组件位于页面底部，不影响原有页面布局

## 组件结构

### HTML结构
```html
<div class="vr-image-upload-section">
    <div class="vr-image-upload-container">
        <h3 class="vr-image-upload-title">VR图片批量上传</h3>
        
        <!-- 上传拖放区域 -->
        <div class="vr-upload-dropzone" id="vrImageUploadDropzone">
            ...
        </div>

        <!-- 预览区域 -->
        <div class="vr-upload-preview" id="vrImageUploadPreview">
            ...
        </div>

        <!-- 进度条 -->
        <div class="vr-upload-progress" id="vrImageUploadProgress">
            ...
        </div>

        <!-- 状态提示 -->
        <div class="vr-upload-status" id="vrImageUploadStatus"></div>

        <!-- 操作按钮 -->
        <div class="vr-upload-actions">
            <button class="vr-button -secondary" id="vrAddMoreBtn">添加更多图片</button>
            <button class="vr-button -primary" id="vrStartUploadBtn">开始上传</button>
        </div>
    </div>
</div>
```

### CSS类名说明

| 类名 | 说明 |
|------|------|
| `vr-image-upload-section` | 组件外层容器 |
| `vr-image-upload-container` | 组件内容容器 |
| `vr-image-upload-title` | 标题样式 |
| `vr-upload-dropzone` | 上传拖放区域 |
| `vr-upload-preview` | 预览区域 |
| `vr-upload-preview_grid` | 预览网格 |
| `vr-upload-preview_item` | 预览项 |
| `vr-upload-progress` | 进度区域 |
| `vr-upload-progress_fill` | 进度条填充 |
| `vr-upload-status` | 状态提示 |
| `vr-button` | 按钮基础类 |
| `vr-button.-primary` | 主要按钮 |
| `vr-button.-secondary` | 次要按钮 |

## 功能特性

### ✅ 核心功能
- **批量上传**：支持一次选择多张图片进行批量上传
- **格式限制**：仅允许JPG、PNG格式
- **大小限制**：单张图片不超过100MB
- **比例验证**：前端验证图片宽高比必须为2:1
- **无刷新上传**：使用XMLHttpRequest异步上传，自动携带Cookie
- **实时进度**：显示整体上传进度和当前文件上传进度
- **预览功能**：上传前可预览图片，支持删除不需要的图片

### ✅ 交互特性
- **拖拽上传**：支持点击和拖拽两种方式选择文件
- **状态反馈**：上传中、成功、失败等状态清晰提示
- **防止重复提交**：上传过程中禁用上传按钮
- **错误处理**：完善的网络错误、超时、服务器错误处理
- **自动重置**：上传完成后2秒自动重置表单

## 使用方法

### 直接使用

组件已集成到页面中，直接访问 `Upload-VR-Image.html` 即可使用：

```
http://localhost:8080/Upload-VR-Image.html
```

### 在页面中定位

组件位于页面底部，在项目详情介绍区块（`.c-editorial`）和封面图片（`.c-cover`）下方。

## 技术实现

### 前端验证

#### 1. 文件格式验证
```javascript
var allowedTypes = ['image/jpeg', 'image/png'];
```

#### 2. 文件大小验证
```javascript
var maxSize = 100 * 1024 * 1024; // 100MB
```

#### 3. 图片比例验证
```javascript
var targetRatio = 2; // 2:1比例
var tolerance = 0.01; // 误差范围
```

### 上传实现

#### XMLHttpRequest配置
```javascript
var xhr = new XMLHttpRequest();
xhr.open('POST', '/api/upload/vr-image', true);
xhr.withCredentials = true; // 携带Cookie
xhr.timeout = 300000; // 5分钟超时
```

#### FormData数据格式
```javascript
var formData = new FormData();
formData.append('file', file);
```

### 后端接口

**接口地址**：`POST /api/upload/vr-image`

**请求参数**：
- `file` (MultipartFile): VR图片文件

**响应格式**：
```json
{
  "success": true,
  "message": "上传成功",
  "data": {
    "url": "/uploads/VRphoto/username/2026/07/uuid.jpg",
    "path": "./uploads/VRphoto/username/2026/07/uuid.jpg",
    "size": 1234567,
    "contentType": "image/jpeg"
  }
}
```

## 自定义配置

### 修改上传接口地址

找到以下代码，修改URL：
```javascript
xhr.open('POST', '/api/upload/vr-image', true);
```

### 修改文件大小限制

找到以下代码，修改maxSize值：
```javascript
var maxSize = 100 * 1024 * 1024; // 100MB
```

### 修改图片比例要求

找到以下代码，修改targetRatio值：
```javascript
var targetRatio = 2; // 2:1比例
var tolerance = 0.01; // 误差范围
```

### 修改超时时间

找到以下代码，修改timeout值（毫秒）：
```javascript
xhr.timeout = 300000; // 5分钟
```

### 修改自动重置时间

找到以下代码，修改setTimeout的延迟时间（毫秒）：
```javascript
setTimeout(resetUpload, 2000); // 2秒后重置
```

## 浏览器兼容性

- ✅ Chrome 60+
- ✅ Firefox 55+
- ✅ Safari 11+
- ✅ Edge 79+

**注意**：使用XMLHttpRequest Level 2和FormData API，不支持IE11及以下版本。

## 注意事项

1. **后端接口必须存在**：确保`/api/upload/vr-image`接口已实现
2. **Cookie配置**：确保后端Cookie配置允许跨域携带（如需要）
3. **CORS配置**：如果前后端分离，需配置CORS允许credentials
4. **文件存储**：后端需按用户专属目录存储，使用UUID重命名
5. **权限校验**：后端需验证用户登录状态

## 测试建议

### 功能测试
- [ ] 单张图片上传
- [ ] 多张图片批量上传
- [ ] 文件格式验证（尝试上传非图片文件）
- [ ] 文件大小验证（尝试上传>100MB文件）
- [ ] 比例验证（尝试上传非2:1比例图片）
- [ ] 拖拽上传功能
- [ ] 删除预览图片功能
- [ ] 添加更多图片功能
- [ ] 重复点击上传按钮测试
- [ ] 网络断开测试
- [ ] 上传超时测试

## 常见问题

### Q1: 上传按钮点击无反应
**A**: 检查是否选择了图片，查看浏览器控制台是否有JavaScript错误

### Q2: 上传成功但图片未显示
**A**: 检查后端接口返回的URL是否正确，确认图片已保存到服务器

### Q3: 进度条不更新
**A**: 检查onprogress事件是否触发，确认e.lengthComputable为true

### Q4: 上传超时
**A**: 检查网络状况，适当增加timeout时间，或优化图片大小
