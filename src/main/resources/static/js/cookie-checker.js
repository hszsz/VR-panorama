/**
 * Cookie检查工具
 * 用于诊断和解决Cookie相关问题
 * 
 * 功能：
 * 1. 检查浏览器Cookie是否启用
 * 2. 检查Session Cookie是否存在
 * 3. 显示所有Cookie列表
 * 4. 提供Cookie操作工具
 */

(function(window) {
    'use strict';
    
    var CookieChecker = {
        /**
         * 检查浏览器Cookie功能是否启用
         * @returns {boolean} true: Cookie启用, false: Cookie被禁用
         */
        isEnabled: function() {
            return navigator.cookieEnabled;
        },
        
        /**
         * 检查Session Cookie是否存在
         * @returns {boolean} true: Session Cookie存在, false: 不存在
         */
        hasSessionCookie: function() {
            return this.get('VRPANO_SESSION_ID') !== null || 
                   this.get('JSESSIONID') !== null;
        },
        
        /**
         * 获取指定Cookie的值
         * @param {string} name Cookie名称
         * @returns {string|null} Cookie值，不存在返回null
         */
        get: function(name) {
            var cookies = document.cookie.split(';');
            for (var i = 0; i < cookies.length; i++) {
                var cookie = cookies[i].trim();
                if (cookie.indexOf(name + '=') === 0) {
                    return decodeURIComponent(cookie.substring(name.length + 1));
                }
            }
            return null;
        },
        
        /**
         * 设置Cookie
         * @param {string} name Cookie名称
         * @param {string} value Cookie值
         * @param {number} days 过期天数
         * @param {string} path Cookie路径
         * @param {string} domain Cookie域名
         * @param {boolean} secure 是否启用Secure属性
         * @param {string} sameSite SameSite属性值
         */
        set: function(name, value, days, path, domain, secure, sameSite) {
            var cookie = name + '=' + encodeURIComponent(value);
            
            if (days) {
                var date = new Date();
                date.setTime(date.getTime() + (days * 24 * 60 * 60 * 1000));
                cookie += '; expires=' + date.toUTCString();
            }
            
            cookie += '; path=' + (path || '/');
            
            if (domain) {
                cookie += '; domain=' + domain;
            }
            
            if (secure) {
                cookie += '; secure';
            }
            
            if (sameSite) {
                cookie += '; sameSite=' + sameSite;
            }
            
            document.cookie = cookie;
        },
        
        /**
         * 删除指定Cookie
         * @param {string} name Cookie名称
         * @param {string} path Cookie路径
         * @param {string} domain Cookie域名
         */
        remove: function(name, path, domain) {
            this.set(name, '', -1, path, domain);
        },
        
        /**
         * 获取所有Cookie列表
         * @returns {Array} Cookie对象数组
         */
        getAll: function() {
            var cookies = document.cookie.split(';');
            var result = [];
            
            for (var i = 0; i < cookies.length; i++) {
                var cookie = cookies[i].trim();
                if (cookie) {
                    var parts = cookie.split('=');
                    if (parts.length >= 2) {
                        result.push({
                            name: parts[0],
                            value: decodeURIComponent(parts[1])
                        });
                    }
                }
            }
            
            return result;
        },
        
        /**
         * 显示Cookie诊断信息
         * @returns {Object} 诊断结果对象
         */
        diagnose: function() {
            var result = {
                cookieEnabled: this.isEnabled(),
                sessionCookieExists: this.hasSessionCookie(),
                allCookies: this.getAll(),
                recommendations: []
            };
            
            // 生成诊断建议
            if (!result.cookieEnabled) {
                result.recommendations.push('浏览器Cookie功能被禁用，请在浏览器设置中启用Cookie');
            }
            
            if (result.cookieEnabled && !result.sessionCookieExists) {
                result.recommendations.push('Session Cookie不存在，可能原因：');
                result.recommendations.push('1. 服务端未正确下发Cookie');
                result.recommendations.push('2. Cookie被浏览器隐私设置阻止');
                result.recommendations.push('3. SameSite策略阻止Cookie');
                result.recommendations.push('4. 使用隐私模式/无痕模式');
            }
            
            if (result.sessionCookieExists) {
                result.recommendations.push('Session Cookie存在，登录状态应该正常保持');
            }
            
            return result;
        },
        
        /**
         * 打印Cookie诊断报告到控制台
         */
        printReport: function() {
            var diagnosis = this.diagnose();
            
            console.log('=== VR全景系统Cookie诊断报告 ===');
            console.log('');
            console.log('1. Cookie功能状态:');
            console.log('   - Cookie启用: ' + (diagnosis.cookieEnabled ? '✅ 是' : '❌ 否'));
            console.log('');
            console.log('2. Session Cookie状态:');
            console.log('   - Session Cookie存在: ' + (diagnosis.sessionCookieExists ? '✅ 是' : '❌ 否'));
            
            if (diagnosis.sessionCookieExists) {
                var sessionId = this.get('VRPANO_SESSION_ID') || this.get('JSESSIONID');
                console.log('   - Session ID: ' + sessionId);
            }
            console.log('');
            console.log('3. 当前所有Cookie:');
            if (diagnosis.allCookies.length === 0) {
                console.log('   - ❌ 无Cookie');
            } else {
                diagnosis.allCookies.forEach(function(cookie) {
                    console.log('   - ' + cookie.name + ': ' + cookie.value);
                });
            }
            console.log('');
            console.log('4. 诊断建议:');
            diagnosis.recommendations.forEach(function(rec, index) {
                console.log('   ' + (index + 1) + '. ' + rec);
            });
            console.log('');
            console.log('=== 诊断完成 ===');
            
            return diagnosis;
        },
        
        /**
         * 测试Cookie写入和读取
         * @returns {boolean} true: 测试成功, false: 测试失败
         */
        test: function() {
            var testName = 'vrpano_cookie_test';
            var testValue = 'test_' + Date.now();
            
            try {
                // 写入测试Cookie
                this.set(testName, testValue, 1);
                
                // 读取测试Cookie
                var readValue = this.get(testName);
                
                // 删除测试Cookie
                this.remove(testName);
                
                // 验证结果
                if (readValue === testValue) {
                    console.log('✅ Cookie测试成功：写入和读取正常');
                    return true;
                } else {
                    console.log('❌ Cookie测试失败：读取值不匹配');
                    return false;
                }
            } catch (e) {
                console.log('❌ Cookie测试失败：' + e.message);
                return false;
            }
        }
    };
    
    // 导出到全局
    window.CookieChecker = CookieChecker;
    
    // 自动执行诊断（延迟执行，确保页面加载完成）
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', function() {
            setTimeout(function() {
                console.log('');
                console.log('自动执行Cookie诊断...');
                CookieChecker.printReport();
            }, 1000);
        });
    } else {
        setTimeout(function() {
            console.log('');
            console.log('自动执行Cookie诊断...');
            CookieChecker.printReport();
        }, 1000);
    }
    
})(window);