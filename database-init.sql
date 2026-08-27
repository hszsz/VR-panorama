-- ========================================
-- VR-Panorama 数据库初始化脚本
-- ========================================

-- 创建数据库（如果不存在）
CREATE DATABASE IF NOT EXISTS vrpano 
DEFAULT CHARACTER SET utf8mb4 
COLLATE utf8mb4_unicode_ci;

-- 使用数据库
USE vrpano;

-- 创建用户并授权（如果用户不存在）
-- 注意：请根据实际情况修改密码
CREATE USER IF NOT EXISTS 'vrpano'@'localhost' IDENTIFIED BY 'vrpano';
GRANT ALL PRIVILEGES ON vrpano.* TO 'vrpano'@'localhost';
FLUSH PRIVILEGES;

-- ========================================
-- 用户表
-- ========================================
DROP TABLE IF EXISTS sys_user;
CREATE TABLE sys_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    username VARCHAR(50) NOT NULL UNIQUE COMMENT '用户名',
    password VARCHAR(100) NOT NULL COMMENT '密码（BCrypt加密）',
    email VARCHAR(100) COMMENT '邮箱',
    phone VARCHAR(20) COMMENT '手机号',
    nickname VARCHAR(50) COMMENT '昵称',
    avatar VARCHAR(200) COMMENT '头像URL',
    role VARCHAR(10) DEFAULT 'USER' COMMENT '角色：USER/ADMIN',
    enabled BOOLEAN DEFAULT TRUE COMMENT '是否启用',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_username (username),
    INDEX idx_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- 作品集表
DROP TABLE IF EXISTS portfolio;
CREATE TABLE portfolio (
id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
title VARCHAR(200) NOT NULL COMMENT '标题',
description TEXT COMMENT '描述',
cover_image VARCHAR(500) COMMENT '封面图片URL',
panorama_url VARCHAR(1000) COMMENT '全景图URL',
category VARCHAR(50) COMMENT '分类',
tags VARCHAR(100) COMMENT '标签',
view_count INT DEFAULT 0 COMMENT '浏览次数',
published BOOLEAN DEFAULT TRUE COMMENT '是否发布',
create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
INDEX idx_category (category),
INDEX idx_published (published),
INDEX idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='作品集表';

-- 新闻表
DROP TABLE IF EXISTS news;
CREATE TABLE news (
id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
title VARCHAR(200) NOT NULL COMMENT '标题',
content TEXT COMMENT '内容',
cover_image VARCHAR(500) COMMENT '封面图片URL',
author VARCHAR(100) COMMENT '作者',
category VARCHAR(50) COMMENT '分类',
view_count INT DEFAULT 0 COMMENT '浏览次数',
published BOOLEAN DEFAULT TRUE COMMENT '是否发布',
publish_time DATETIME COMMENT '发布时间',
create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
INDEX idx_category (category),
INDEX idx_published (published),
INDEX idx_publish_time (publish_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='新闻表';

-- 项目表
DROP TABLE IF EXISTS project;
CREATE TABLE project (
id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
title VARCHAR(200) NOT NULL COMMENT '标题',
description TEXT COMMENT '描述',
cover_image VARCHAR(500) COMMENT '封面图片URL',
project_url VARCHAR(1000) COMMENT '项目URL',
category VARCHAR(50) COMMENT '分类',
client VARCHAR(100) COMMENT '客户',
location VARCHAR(100) COMMENT '地点',
start_date DATETIME COMMENT '开始日期',
end_date DATETIME COMMENT '结束日期',
status VARCHAR(20) DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/COMPLETED/CANCELLED',
view_count INT DEFAULT 0 COMMENT '浏览次数',
published BOOLEAN DEFAULT TRUE COMMENT '是否发布',
create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
INDEX idx_category (category),
INDEX idx_status (status),
INDEX idx_published (published)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='项目表';


-- 插入测试用户（密码都是123456，BCrypt加密后）
INSERT INTO sys_user (username, password, email, nickname, role) VALUES
('admin', '$2a$10$N.zmdr9k7uOCQb376NoUnuTJ8iAt6Z5EHsM8lE9lBOsl7iKTVKIUi', 'admin@vrpano.com', '管理员', 'ADMIN'),
('testuser', '$2a$10$N.zmdr9k7uOCQb376NoUnuTJ8iAt6Z5EHsM8lE9lBOsl7iKTVKIUi', 'test@vrpano.com', '测试用户', 'USER');

-- 插入测试作品集数据
INSERT INTO portfolio (title, description, cover_image, panorama_url, category, tags, published) VALUES
('故宫全景漫游', '北京故宫博物院360度全景展示，感受皇家建筑的宏伟与精美', '/uploads/2024/01/gugong-cover.jpg', '/uploads/2024/01/gugong-panorama.jpg', '文化古迹', '故宫,北京,全景', TRUE),
('上海外滩夜景', '黄浦江畔的璀璨夜景，东方明珠与陆家嘴金融区的壮丽景色', '/uploads/2024/01/waitan-cover.jpg', '/uploads/2024/01/waitan-panorama.jpg', '城市风光', '上海,外滩,夜景', TRUE),
('张家界天门山', '天门洞开，云海翻腾，体验大自然的鬼斧神工', '/uploads/2024/01/zhangjiajie-cover.jpg', '/uploads/2024/01/zhangjiajie-panorama.jpg', '自然风光', '张家界,天门山,云海', TRUE),
('杭州西湖春色', '断桥残雪，苏堤春晓，领略江南水乡的诗情画意', '/uploads/2024/01/xihu-cover.jpg', '/uploads/2024/01/xihu-panorama.jpg', '自然风光', '杭州,西湖,春天', TRUE),
('成都大熊猫基地', '近距离观察国宝大熊猫的日常生活，感受萌态十足的自然之美', '/uploads/2024/01/panda-cover.jpg', '/uploads/2024/01/panda-panorama.jpg', '动物生态', '成都,大熊猫,保护', TRUE);

-- 插入测试新闻数据
INSERT INTO news (title, content, cover_image, author, category, published, publish_time) VALUES
('VR全景技术新突破', '最新VR全景拍摄技术实现8K超高清画质，为用户带来更加沉浸式的视觉体验。新技术采用多镜头同步拍摄算法，有效减少了拼接缝和畸变问题。', '/uploads/2024/01/news-vr-tech.jpg', '技术部', '技术动态', TRUE, NOW()),
('2024年度优秀作品评选', '经过专家评审团的严格筛选，本年度共有50件作品入选优秀作品集。这些作品涵盖了文化古迹、自然风光、城市建筑等多个领域。', '/uploads/2024/01/news-award.jpg', '编辑部', '行业资讯', TRUE, NOW()),
('VR全景在旅游行业的应用', '随着VR技术的普及，越来越多的旅游景区开始采用全景展示方式，让游客在出行前就能提前感受目的地魅力，大大提升了旅游体验。', '/uploads/2024/01/news-tourism.jpg', '市场部', '行业应用', TRUE, NOW());

-- 插入测试项目数据
INSERT INTO project (title, description, cover_image, category, client, location, status, published) VALUES
 ('故宫数字化保护项目', '利用VR全景技术对故宫建筑群进行数字化保存，为文化遗产保护提供技术支持', '/uploads/2024/01/project-gugong.jpg', '文化保护', '故宫博物院', '北京', 'COMPLETED', TRUE),
 ('智慧城市可视化平台', '基于VR全景的城市规划展示系统，帮助决策者更直观地了解城市发展蓝图', '/uploads/2024/01/project-smartcity.jpg', '智慧城市', '某市规划局', '上海', 'ACTIVE', TRUE),
 ('虚拟博物馆建设', '打造线上虚拟博物馆，让观众足不出户就能欣赏珍贵文物和艺术作品', '/uploads/2024/01/project-museum.jpg', '文化教育', '国家博物馆', '北京', 'ACTIVE', TRUE);

-- ========================================
-- 验证数据
-- ========================================
SELECT '数据库初始化完成！' AS message;
SELECT COUNT(*) AS user_count FROM sys_user;
