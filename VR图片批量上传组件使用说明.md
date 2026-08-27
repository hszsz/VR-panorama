# VR图片批量上传组件使用说明

## 组件概述

本组件是一个独立的VR图片批量上传弹窗，参考了现有的"VR视频上传"模块的UI风格和交互逻辑，专门用于在项目详情介绍区块等场景中上传VR全景图片资源。

## 文件位置

```
src/main/resources/templates/VR-Image-Batch-Upload.html
```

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

### 方法一：直接打开组件页面

在浏览器中直接访问：
```
http://localhost:8080/VR-Image-Batch-Upload.html
```

### 方法二：在项目详情页中集成

#### 1. 在页面中添加触发按钮

```html
<button class="c-button -primary" id="openImageUploadBtn">
    <span class="c-button_label">上传VR图片</span>
</button>
```

#### 2. 在页面底部引入组件

```html
<!-- VR图片批量上传组件 -->
<div class="c-fixed-window" id="vrImageUploadWindow" style="display: none;">
    <!-- 组件内容（从VR-Image-Batch-Upload.html复制） -->
</div>

<script>
// 打开上传窗口
document.getElementById('openImageUploadBtn').addEventListener('click', function() {
    document.getElementById('vrImageUploadWindow').style.display = 'block';
});
</script>
```

#### 3. 或者使用iframe嵌入

```html
<button class="c-button -primary" onclick="openImageUpload()">
    <span class="c-button_label">上传VR图片</span>
</button>

<script>
function openImageUpload() {
    window.open('/VR-Image-Batch-Upload.html', 'vrImageUpload', 
        'width=1200,height=675,scrollbars=yes,resizable=yes');
}
</script>
```

## 技术实现

### 前端验证

#### 1. 文件格式验证
```javascript
// 仅允许JPG和PNG
var allowedTypes = ['image/jpeg', 'image/png'];
```

#### 2. 文件大小验证
```javascript
// 限制100MB
var maxSize = 100 * 1024 * 1024; // 100MB
```

#### 3. 图片比例验证
```javascript
// 验证2:1比例，允许1%误差
var targetRatio = 2;
var tolerance = 0.01;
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

## UI结构说明

### 主要区域

1. **标题区域**
   - 显示"VR图片批量上传"

2. **上传拖放区域**
   - 图标：📷
   - 提示文字
   - 格式说明
   - 隐藏的file input

3. **预览区域**
   - 网格布局显示已选图片
   - 每张图片显示缩略图
   - 右上角删除按钮
   - 边框颜色标识验证状态

4. **进度区域**
   - 进度条
   - 进度百分比文字

5. **状态提示区域**
   - 错误提示（红色背景）
   - 成功提示（蓝色背景）
   - 信息提示（灰色背景）

6. **操作按钮区域**
   - "添加更多图片"按钮（次要按钮）
   - "开始上传"按钮（主要按钮）

### CSS类名说明

| 类名 | 说明 |
|------|------|
| `c-fixed-window` | 固定窗口容器 |
| `c-fixed-window_content` | 窗口内容区域 |
| `c-upload-dropzone` | 上传拖放区域 |
| `c-upload-preview` | 预览区域 |
| `c-upload-preview_grid` | 预览网格 |
| `c-upload-preview_item` | 预览项 |
| `c-upload-progress` | 进度区域 |
| `c-upload-progress_fill` | 进度条填充 |
| `c-upload-status` | 状态提示 |
| `c-button` | 按钮基础类 |
| `c-button.-primary` | 主要按钮 |
| `c-button.-secondary` | 次要按钮 |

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

## 与视频上传模块的差异

| 特性 | 视频上传 | 图片上传 |
|------|---------|---------|
| 图标 | 🎬 | 📷 |
| 支持格式 | MP4、MOV、WebM | JPG、PNG |
| 大小限制 | 2GB | 100MB |
| 比例要求 | 2:1 | 2:1 |
| 上传接口 | /api/upload/vr-video | /api/upload/vr-image |
| 预览类型 | video元素 | img元素 |
| 模拟上传 | 是（simulateUpload） | 否（真实上传） |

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

### 兼容性测试
- [ ] Chrome浏览器
- [ ] Firefox浏览器
- [ ] Safari浏览器
- [ ] Edge浏览器

## 后续优化建议

1. **图片压缩**：上传前自动压缩图片，减少上传时间
2. **断点续传**：针对大文件支持断点续传
3. **上传队列**：支持暂停、恢复、取消上传
4. **历史记录**：保存上传历史记录
5. **图片编辑**：支持简单的裁剪、旋转等编辑功能
6. **缩略图优化**：生成不同尺寸的缩略图
7. **EXIF信息**：保留和显示图片EXIF信息

## 常见问题

### Q1: 上传按钮点击无反应
**A**: 检查是否选择了图片，查看浏览器控制台是否有JavaScript错误

### Q2: 上传成功但图片未显示
**A**: 检查后端接口返回的URL是否正确，确认图片已保存到服务器

### Q3: 进度条不更新
**A**: 检查onprogress事件是否触发，确认e.lengthComputable为true

### Q4: 上传超时
**A**: 检查网络状况，适当增加timeout时间，或优化图片大小

## 技术支持

如有问题，请检查：
1. 浏览器控制台错误信息
2. 网络请求是否正常
3. 后端接口日志
4. 文件大小和格式是否符合要求
