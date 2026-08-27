# VR图片与视频上传功能详细技术要求

## 一、概述

本文档基于VR-Panorama项目现有资源，为"Upload-VR-Image"和"Upload-VR-Video"两个页面制定上传预览功能的详细技术要求。实现无需页面刷新的文件上传预览功能，提供良好的用户体验。

## 二、功能需求

### 2.1 核心功能

| 功能模块 | 图片上传页面 | 视频上传页面 |
|---------|------------|------------|
| 文件选择 | 支持 | 支持 |
| 即时预览 | 静态图片预览 | 视频第一帧预览 |
| 缩略图尺寸 | ${thumbnail_width}×${thumbnail_height}px | ${thumbnail_width}×${thumbnail_height}px |
| 响应式设计 | 支持 | 支持 |
| 加载状态提示 | 支持 | 支持 |
| 错误提示 | 支持 | 支持 |
| 无刷新上传 | 支持 | 支持 |

### 2.2 文件选择功能

#### 2.2.1 选择方式
- 点击上传区域打开文件选择对话框
- 支持拖拽文件到上传区域
- 支持批量选择多个文件

#### 2.2.2 支持的格式

**图片格式：**
- JPEG (.jpg, .jpeg)
- PNG (.png)
- GIF (.gif)
- WebP (.webp)

**视频格式：**
- MP4 (.mp4)
- WebM (.webm)
- OGG (.ogg)
- MOV (.mov)

#### 2.2.3 文件大小限制
- 图片：最大 100MB
- 视频：最大 500MB

## 三、缩略图预览技术要求

### 3.1 图片预览

#### 3.1.1 预览生成方式
```javascript
// 使用 FileReader API 读取本地文件
const reader = new FileReader();
reader.onload = function(e) {
    const previewUrl = e.target.result;
    // 设置缩略图src
    thumbnailImg.src = previewUrl;
};
reader.readAsDataURL(file);
```

#### 3.1.2 缩略图尺寸规范
- 宽度：${thumbnail_width}px
- 高度：${thumbnail_height}px
- 保持原始宽高比，使用 object-fit: cover 裁剪
- CSS 实现：
```css
.thumbnail-container {
    width: ${thumbnail_width}px;
    height: ${thumbnail_height}px;
    overflow: hidden;
}

.thumbnail-img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    object-position: center;
}
```

### 3.2 视频预览

#### 3.2.1 第一帧提取方式
```javascript
// 创建隐藏的video元素
const video = document.createElement('video');
video.preload = 'metadata';
video.src = URL.createObjectURL(file);

video.onloadeddata = function() {
    // 跳转到第一帧
    video.currentTime = 0;
};

video.onseeked = function() {
    // 绘制到canvas
    const canvas = document.createElement('canvas');
    canvas.width = ${thumbnail_width};
    canvas.height = ${thumbnail_height};
    const ctx = canvas.getContext('2d');
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    
    // 转换为图片URL
    const thumbnailUrl = canvas.toDataURL('image/jpeg', 0.8);
    thumbnailImg.src = thumbnailUrl;
    
    // 释放资源
    URL.revokeObjectURL(video.src);
};
```

#### 3.2.2 视频缩略图尺寸规范
- 与图片缩略图尺寸一致：${thumbnail_width}×${thumbnail_height}px
- 使用 canvas 绘制第一帧
- 输出格式：JPEG，质量 0.8

## 四、响应式设计规范

### 4.1 断点设置

| 设备类型 | 屏幕宽度 | 缩略图尺寸调整 |
|---------|---------|--------------|
| 桌面大屏 | ≥1200px | ${thumbnail_width}×${thumbnail_height}px |
| 桌面中屏 | 992px-1199px | 按比例缩小至 80% |
| 平板 | 768px-991px | 按比例缩小至 60% |
| 手机 | <768px | 按比例缩小至 50%，最大宽度 100% |

### 4.2 CSS 响应式实现

```css
.thumbnail-container {
    width: ${thumbnail_width}px;
    height: ${thumbnail_height}px;
    max-width: 100%;
}

@media (max-width: 1199px) {
    .thumbnail-container {
        width: calc(${thumbnail_width}px * 0.8);
        height: calc(${thumbnail_height}px * 0.8);
    }
}

@media (max-width: 991px) {
    .thumbnail-container {
        width: calc(${thumbnail_width}px * 0.6);
        height: calc(${thumbnail_height}px * 0.6);
    }
}

@media (max-width: 767px) {
    .thumbnail-container {
        width: 100%;
        height: auto;
        aspect-ratio: ${thumbnail_width} / ${thumbnail_height};
    }
}
```

### 4.3 预览区域布局

```css
.preview-area {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(${thumbnail_width}px, 1fr));
    gap: 16px;
    padding: 16px;
}

@media (max-width: 767px) {
    .preview-area {
        grid-template-columns: repeat(2, 1fr);
        gap: 8px;
        padding: 8px;
    }
}
```

## 五、加载状态提示

### 5.1 加载状态类型

| 状态 | 触发时机 | 显示内容 |
|-----|---------|---------|
| 文件读取中 | 选择文件后 | 加载动画 + "正在读取文件..." |
| 视频帧提取中 | 视频文件 loadeddata | 加载动画 + "正在生成预览..." |
| 上传中 | 点击上传按钮 | 进度条 + 百分比 |
| 上传成功 | 服务器返回成功 | 成功图标 + 提示文字 |
| 上传失败 | 服务器返回失败 | 错误图标 + 错误信息 |

### 5.2 加载动画实现

```css
.loading-spinner {
    width: 40px;
    height: 40px;
    border: 3px solid #f3f3f3;
    border-top: 3px solid #3498db;
    border-radius: 50%;
    animation: spin 1s linear infinite;
}

@keyframes spin {
    0% { transform: rotate(0deg); }
    100% { transform: rotate(360deg); }
}

.loading-overlay {
    position: absolute;
    top: 0;
    left: 0;
    right: 0;
    bottom: 0;
    background: rgba(255, 255, 255, 0.9);
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 8px;
}
```

### 5.3 进度条实现

```html
<div class="upload-progress">
    <div class="progress-bar">
        <div class="progress-fill" style="width: 0%"></div>
    </div>
    <span class="progress-text">0%</span>
</div>
```

```css
.upload-progress {
    width: 100%;
    margin: 16px 0;
}

.progress-bar {
    width: 100%;
    height: 8px;
    background: #e0e0e0;
    border-radius: 4px;
    overflow: hidden;
}

.progress-fill {
    height: 100%;
    background: linear-gradient(90deg, #4CAF50, #8BC34A);
    transition: width 0.3s ease;
}
```

## 六、错误处理规范

### 6.1 错误类型与提示

| 错误类型 | 触发条件 | 提示信息 |
|---------|---------|---------|
| 格式错误 | 文件格式不支持 | "不支持的文件格式，请选择 ${supportedFormats}" |
| 大小超限 | 文件超过大小限制 | "文件过大，图片不超过100MB，视频不超过500MB" |
| 读取失败 | FileReader 读取失败 | "文件读取失败，请重试" |
| 视频提取失败 | 无法提取视频第一帧 | "无法生成视频预览，请检查文件是否损坏" |
| 网络错误 | 上传时网络断开 | "网络连接失败，请检查网络后重试" |
| 超时错误 | 上传超过5分钟 | "上传超时，请检查网络后重试" |
| 服务器错误 | 服务器返回5xx | "服务器错误，请稍后重试" |
| 未登录 | 会话过期 | "登录已过期，请重新登录" |

### 6.2 错误提示UI

```html
<div class="error-message" style="display: none;">
    <span class="error-icon">⚠️</span>
    <span class="error-text"></span>
    <button class="error-dismiss">×</button>
</div>
```

```css
.error-message {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 12px 16px;
    background: #fff3f3;
    border: 1px solid #ffcdd2;
    border-radius: 4px;
    color: #c62828;
    margin: 8px 0;
}

.error-icon {
    font-size: 18px;
}

.error-text {
    flex: 1;
    font-size: 14px;
}

.error-dismiss {
    background: none;
    border: none;
    font-size: 20px;
    cursor: pointer;
    color: #c62828;
}
```

### 6.3 错误处理逻辑

```javascript
function showError(message, element) {
    const errorDiv = element.querySelector('.error-message') || createErrorElement();
    errorDiv.querySelector('.error-text').textContent = message;
    errorDiv.style.display = 'flex';
    
    // 5秒后自动消失
    setTimeout(() => {
        errorDiv.style.display = 'none';
    }, 5000);
}

function validateFile(file, type) {
    const errors = [];
    
    // 格式验证
    const allowedFormats = type === 'image' 
        ? ['image/jpeg', 'image/png', 'image/gif', 'image/webp']
        : ['video/mp4', 'video/webm', 'video/ogg', 'video/quicktime'];
    
    if (!allowedFormats.includes(file.type)) {
        errors.push('不支持的文件格式');
    }
    
    // 大小验证
    const maxSize = type === 'image' ? 100 * 1024 * 1024 : 500 * 1024 * 1024;
    if (file.size > maxSize) {
        errors.push('文件大小超过限制');
    }
    
    return errors;
}
```

## 七、前端技术实现

### 7.1 技术栈

- **HTML5**：File API、Drag and Drop API
- **CSS3**：Flexbox/Grid、Media Queries、Transitions
- **JavaScript (ES6+)**：Promise、async/await、FileReader API
- **Canvas API**：视频帧提取

### 7.2 核心API使用

#### 7.2.1 文件选择
```javascript
// 点击选择
fileInput.addEventListener('change', handleFileSelect);

// 拖拽选择
dropZone.addEventListener('dragover', (e) => {
    e.preventDefault();
    dropZone.classList.add('drag-over');
});

dropZone.addEventListener('drop', (e) => {
    e.preventDefault();
    dropZone.classList.remove('drag-over');
    const files = e.dataTransfer.files;
    handleFiles(files);
});
```

#### 7.2.2 文件预览
```javascript
async function generatePreview(file, type) {
    try {
        showLoading('正在生成预览...');
        
        if (type === 'image') {
            return await generateImagePreview(file);
        } else if (type === 'video') {
            return await generateVideoPreview(file);
        }
    } catch (error) {
        showError('预览生成失败: ' + error.message);
        return null;
    } finally {
        hideLoading();
    }
}
```

#### 7.2.3 无刷新上传
```javascript
async function uploadFile(file) {
    const formData = new FormData();
    formData.append('file', file);
    
    const xhr = new XMLHttpRequest();
    
    // 进度监听
    xhr.upload.addEventListener('progress', (e) => {
        if (e.lengthComputable) {
            const percent = Math.round((e.loaded / e.total) * 100);
            updateProgress(percent);
        }
    });
    
    return new Promise((resolve, reject) => {
        xhr.onload = () => {
            if (xhr.status === 200) {
                resolve(JSON.parse(xhr.responseText));
            } else {
                reject(new Error('上传失败'));
            }
        };
        
        xhr.onerror = () => reject(new Error('网络错误'));
        xhr.ontimeout = () => reject(new Error('上传超时'));
        
        xhr.open('POST', '/api/upload/vr-image');
        xhr.withCredentials = true;
        xhr.timeout = 300000; // 5分钟
        xhr.send(formData);
    });
}
```

## 八、后端接口要求

### 8.1 图片上传接口

**接口地址：** `POST /api/upload/vr-image`

**请求参数：**
| 参数名 | 类型 | 必填 | 说明 |
|-------|------|-----|------|
| file | MultipartFile | 是 | 图片文件 |

**响应格式：**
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

### 8.2 视频上传接口

**接口地址：** `POST /api/upload/vr-video`

**请求参数：**
| 参数名 | 类型 | 必填 | 说明 |
|-------|------|-----|------|
| file | MultipartFile | 是 | 视频文件 |

**响应格式：**
```json
{
    "success": true,
    "message": "上传成功",
    "data": {
        "url": "/uploads/VRvideo/username/2026/07/uuid.mp4",
        "path": "./uploads/VRvideo/username/2026/07/uuid.mp4",
        "size": 12345678,
        "contentType": "video/mp4",
        "thumbnailUrl": "/uploads/VRvideo/thumbnails/uuid.jpg"
    }
}
```

### 8.3 后端验证规则

**图片验证：**
- 格式：JPG、PNG、GIF、WebP
- 大小：≤ 100MB
- 尺寸比例：建议 2:1（全景图）

**视频验证：**
- 格式：MP4、WebM、OGG、MOV
- 大小：≤ 500MB
- 时长：≤ 30分钟

## 九、页面结构规范

### 9.1 上传区域HTML结构

```html
<div class="upload-container">
    <!-- 上传区域 -->
    <div class="upload-dropzone" id="dropZone">
        <input type="file" id="fileInput" accept="image/*,video/*" multiple hidden>
        <div class="upload-placeholder">
            <div class="upload-icon">📁</div>
            <p>点击或拖拽文件到此处上传</p>
            <p class="upload-hint">支持 JPG、PNG、MP4 等格式</p>
        </div>
    </div>
    
    <!-- 预览区域 -->
    <div class="preview-area" id="previewArea"></div>
    
    <!-- 进度区域 -->
    <div class="upload-progress-container" id="progressContainer" style="display: none;">
        <div class="progress-bar">
            <div class="progress-fill" id="progressFill"></div>
        </div>
        <span class="progress-text" id="progressText">0%</span>
    </div>
    
    <!-- 操作按钮 -->
    <div class="upload-actions">
        <button type="button" id="uploadBtn" class="btn-primary" disabled>
            开始上传
        </button>
        <button type="button" id="clearBtn" class="btn-secondary" disabled>
            清空
        </button>
    </div>
    
    <!-- 错误提示区域 -->
    <div class="error-container" id="errorContainer"></div>
</div>
```

### 9.2 缩略图预览HTML结构

```html
<div class="preview-item" data-index="0">
    <div class="thumbnail-container">
        <img class="thumbnail-img" src="" alt="预览图">
        <div class="loading-overlay" style="display: none;">
            <div class="loading-spinner"></div>
            <span class="loading-text">加载中...</span>
        </div>
        <button class="remove-btn" title="删除">×</button>
    </div>
    <div class="file-info">
        <span class="file-name"></span>
        <span class="file-size"></span>
    </div>
</div>
```

## 十、交互行为规范

### 10.1 文件选择流程

```
用户点击/拖拽 → 验证文件 → 显示加载状态 → 生成预览 → 显示缩略图
                ↓ 验证失败
           显示错误提示 → 保持原有状态
```

### 10.2 上传流程

```
点击上传 → 显示进度条 → 逐文件上传 → 更新进度 → 显示结果
            ↓ 上传失败
       显示错误 → 允许重试或跳过
```

### 10.3 删除预览

```
点击删除按钮 → 确认删除 → 移除缩略图 → 更新上传按钮状态
```

## 十一、性能优化要求

### 11.1 图片优化

- 缩略图使用 JPEG 格式，质量 0.8
- 大图片限制最大尺寸为 1920px 宽度
- 使用 `loading="lazy"` 延迟加载

### 11.2 视频优化

- 视频帧提取使用 320×180 分辨率
- 输出 JPEG 格式，质量 0.7
- 提取完成后立即释放 video 元素

### 11.3 内存管理

```javascript
// 及时释放 Blob URL
URL.revokeObjectURL(objectUrl);

// 清空预览时释放资源
function clearPreviews() {
    previewArea.innerHTML = '';
    // 释放所有 Blob URL
    previewUrls.forEach(url => URL.revokeObjectURL(url));
    previewUrls = [];
}
```

## 十二、浏览器兼容性

| 浏览器 | 最低版本 | 备注 |
|-------|---------|------|
| Chrome | 60+ | 完全支持 |
| Firefox | 55+ | 完全支持 |
| Safari | 11+ | 完全支持 |
| Edge | 79+ | 完全支持 |
| IE | 不支持 | 需降级处理 |

### 12.1 降级方案

对于不支持 File API 的浏览器：
- 显示提示信息："您的浏览器不支持此功能，请升级浏览器"
- 保留传统的表单提交方式

## 十三、安全要求

### 13.1 前端安全

- 验证文件 MIME 类型
- 限制文件大小
- 防止 XSS：对文件名进行转义
- 使用 HTTPS 传输

### 13.2 后端安全

- 验证用户登录状态
- 检查文件魔数（magic number）
- 限制上传频率
- 病毒扫描（可选）

## 十四、测试要求

### 14.1 功能测试用例

| 测试项 | 测试内容 | 预期结果 |
|-------|---------|---------|
| 图片选择 | 选择 JPG 图片 | 显示缩略图预览 |
| 图片选择 | 选择 PNG 图片 | 显示缩略图预览 |
| 图片选择 | 选择非图片文件 | 显示格式错误提示 |
| 视频选择 | 选择 MP4 视频 | 显示第一帧预览 |
| 视频选择 | 选择非视频文件 | 显示格式错误提示 |
| 文件大小 | 选择超大文件 | 显示大小超限提示 |
| 批量上传 | 选择多个文件 | 全部显示预览 |
| 删除预览 | 点击删除按钮 | 移除对应缩略图 |
| 无刷新上传 | 完成上传 | 页面不刷新，显示结果 |
| 响应式 | 调整窗口大小 | 缩略图自适应布局 |

### 14.2 兼容性测试

- 主流浏览器功能测试
- 移动端触摸操作测试
- 不同分辨率显示测试

## 十五、实施建议

### 15.1 开发优先级

1. **第一阶段**：基础预览功能
   - 图片静态预览
   - 视频第一帧提取
   - 基础错误处理

2. **第二阶段**：交互优化
   - 加载状态提示
   - 进度条显示
   - 拖拽上传

3. **第三阶段**：体验提升
   - 响应式优化
   - 动画效果
   - 性能优化

### 15.2 现有代码复用

基于项目现有的 `VR图片上传无刷新改造说明.md` 中的实现：
- 复用 XMLHttpRequest 异步上传机制
- 复用 Cookie 自动携带配置
- 复用错误处理框架
- 复用进度显示组件

## 十六、附录

### 16.1 缩略图尺寸配置

```javascript
const THUMBNAIL_CONFIG = {
    width: ${thumbnail_width},
    height: ${thumbnail_height},
    imageQuality: 0.8,
    videoQuality: 0.7,
    videoMaxWidth: 320,
    videoMaxHeight: 180
};
```

### 16.2 文件格式配置

```javascript
const FILE_CONFIG = {
    image: {
        maxSize: 100 * 1024 * 1024, // 100MB
        allowedTypes: ['image/jpeg', 'image/png', 'image/gif', 'image/webp']
    },
    video: {
        maxSize: 500 * 1024 * 1024, // 500MB
        allowedTypes: ['video/mp4', 'video/webm', 'video/ogg', 'video/quicktime']
    }
};
```

### 16.3 参考文档

- VR图片上传无刷新改造说明.md
- VR图片上传组件样式调整说明.md
- VR图片批量上传组件使用说明.md
