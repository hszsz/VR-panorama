(function(window) {
    'use strict';

    var STORAGE_KEY = 'userAuthStatus';
    var SIMPLE_STORAGE_KEY = 'vrpano_logged_in';
    var ENCRYPTION_KEY = 'vrpano_auth_2024';
    var isLoggedIn = false;
    var authTimestamp = null;
    var hasCheckedStatus = false;

    function getCurrentPath() {
        return window.location.pathname;
    }

    function isPublicPage() {
        var path = getCurrentPath();
        return path === '/' || path === '/index' || path === '/index.html' ||
               path === '/Login' || path === '/Login.html' ||
               path === '/Register' || path === '/Register.html';
    }

    function isUserAccessiblePath() {
        var path = getCurrentPath();
        // Users角色可访问的路径（需要登录）
        return path.startsWith('/case-studies') ||
               path.startsWith('/contact') ||
               path.startsWith('/jobs') ||
               path.startsWith('/static') ||
               path.startsWith('/studio');
    }

    function isLoginPage() {
        var path = getCurrentPath();
        return path === '/Login' || path === '/Login.html';
    }

    function isRegisterPage() {
        var path = getCurrentPath();
        return path === '/Register' || path === '/Register.html';
    }

    function isIndexPage() {
        var path = getCurrentPath();
        return path === '/' || path === '/index' || path === '/index.html';
    }

    function isResultPage() {
        var path = getCurrentPath();
        return path.indexOf('/api/auth/LoginResult') !== -1 || 
               path.indexOf('/api/auth/RegisterResult') !== -1;
    }

    function simpleEncrypt(text) {
        if (!text) return '';
        try {
            var encrypted = [];
            for (var i = 0; i < text.length; i++) {
                encrypted.push(String.fromCharCode(text.charCodeAt(i) ^ ENCRYPTION_KEY.charCodeAt(i % ENCRYPTION_KEY.length)));
            }
            return encrypted.join('');
        } catch (e) {
            return text;
        }
    }

    function simpleDecrypt(text) {
        return simpleEncrypt(text);
    }

    function saveAuthStatus(status) {
        isLoggedIn = status;
        authTimestamp = status ? Date.now() : null;
        
        try {
            if (status) {
                // 使用新的简化存储方式
                sessionStorage.setItem(SIMPLE_STORAGE_KEY, 'true');
                
                // 同时保留旧的加密存储方式（兼容性）
                var authData = JSON.stringify({
                    isLoggedIn: true,
                    timestamp: Date.now()
                });
                sessionStorage.setItem(STORAGE_KEY, simpleEncrypt(authData));
            } else {
                sessionStorage.removeItem(SIMPLE_STORAGE_KEY);
                sessionStorage.removeItem(STORAGE_KEY);
            }
        } catch (e) {
            console.warn('sessionStorage unavailable, authentication status will not persist');
        }
    }

    function loadAuthStatus() {
        hasCheckedStatus = true;
        isLoggedIn = false;
        authTimestamp = null;

        try {
            // 首先检查新的简化存储方式
            var simpleStatus = sessionStorage.getItem(SIMPLE_STORAGE_KEY);
            if (simpleStatus === 'true') {
                isLoggedIn = true;
                authTimestamp = Date.now();
                return isLoggedIn;
            }
            
            // 如果没有简化存储，检查旧的加密存储方式（兼容性）
            var encryptedData = sessionStorage.getItem(STORAGE_KEY);
            if (encryptedData) {
                var authData = simpleDecrypt(encryptedData);
                var parsed = JSON.parse(authData);
                if (parsed && parsed.isLoggedIn === true && parsed.timestamp) {
                    isLoggedIn = true;
                    authTimestamp = parsed.timestamp;
                    
                    // 同时更新新的简化存储方式
                    sessionStorage.setItem(SIMPLE_STORAGE_KEY, 'true');
                }
            }
        } catch (e) {
            console.warn('Failed to load auth status from sessionStorage:', e);
        }

        return isLoggedIn;
    }

    function checkServerAuthStatus(callback) {
        if (!window.fetch) {
            if (callback) callback(isLoggedIn);
            return;
        }

        fetch('/api/auth/status', {
            method: 'GET',
            credentials: 'include',  // 重要：包含Cookie
            cache: 'no-cache'
        })
        .then(function(response) {
            if (!response.ok) {
                throw new Error('Network response was not ok');
            }
            return response.json();
        })
        .then(function(data) {
            var serverLoggedIn = data && data.data === true;
            
            // 同步服务端Session状态到前端sessionStorage
            if (serverLoggedIn !== isLoggedIn) {
                if (serverLoggedIn) {
                    // 服务端Session有效，更新前端状态
                    isLoggedIn = true;
                    sessionStorage.setItem(SIMPLE_STORAGE_KEY, 'true');
                    authTimestamp = Date.now();
                    
                    // 同时更新旧的加密存储（兼容性）
                    var authData = JSON.stringify({
                        isLoggedIn: true,
                        timestamp: Date.now()
                    });
                    sessionStorage.setItem(STORAGE_KEY, simpleEncrypt(authData));
                } else {
                    // 服务端Session无效，清除前端状态
                    isLoggedIn = false;
                    sessionStorage.removeItem(SIMPLE_STORAGE_KEY);
                    sessionStorage.removeItem(STORAGE_KEY);
                    authTimestamp = null;
                }
            }
            
            if (callback) callback(serverLoggedIn);
        })
        .catch(function() {
            if (callback) callback(isLoggedIn);
        });
    }

    function checkForRedirectLoop(targetUrl) {
        var currentPath = getCurrentPath();
        var targetPath = targetUrl;
        
        if (targetPath.indexOf('?') !== -1) {
            targetPath = targetPath.substring(0, targetPath.indexOf('?'));
        }
        
        if (targetPath.indexOf('#') !== -1) {
            targetPath = targetPath.substring(0, targetPath.indexOf('#'));
        }

        var isSamePath = currentPath === targetPath || 
                        (currentPath === '/' && targetPath === '/') ||
                        (currentPath === '/Login' && targetPath === '/Login');

        return isSamePath;
    }

    function redirectToLogin(withOriginalUrl) {
        var loginUrl = '/Login';
        
        if (withOriginalUrl) {
            var currentUrl = window.location.href;
            if (currentUrl && !isLoginPage() && !isRegisterPage()) {
                loginUrl += '?redirect=' + encodeURIComponent(currentUrl);
            }
        }

        if (checkForRedirectLoop(loginUrl)) {
            console.warn('Preventing redirect loop to:', loginUrl);
            return;
        }

        window.location.href = loginUrl;
    }

    function shouldInterceptLink(href, target) {
        if (!href) return false;
        if (href.startsWith('#')) return false;
        if (href.startsWith('javascript:')) return false;
        if (href === '') return false;
        if (isLoggedIn) return false;

        // 检查是否是Users角色可访问的路径
        var isUserPath = href.startsWith('/case-studies') ||
                        href.startsWith('/contact') ||
                        href.startsWith('/jobs') ||
                        href.startsWith('/static') ||
                        href.startsWith('/studio');

        // 如果是Users路径且未登录，需要拦截
        if (isUserPath) {
            return true;
        }

        var isRegisterLink = false;
        if (target && target.classList) {
            isRegisterLink = target.classList.contains('register-link');
        }
        if (!isRegisterLink && target) {
            var parent = target;
            while (parent) {
                if (parent.classList && parent.classList.contains('register-link')) {
                    isRegisterLink = true;
                    break;
                }
                parent = parent.parentNode;
            }
        }

        var isBackToLoginLink = false;
        if (target && target.classList) {
            isBackToLoginLink = target.classList.contains('back-to-login');
        }
        if (!isBackToLoginLink && target) {
            var parent2 = target;
            while (parent2) {
                if (parent2.classList && parent2.classList.contains('back-to-login')) {
                    isBackToLoginLink = true;
                    break;
                }
                parent2 = parent2.parentNode;
            }
        }

        if (isLoginPage()) {
            if (isRegisterLink) return false;
            return true;
        }

        if (isRegisterPage()) {
            if (isBackToLoginLink) return false;
            return true;
        }

        if (isIndexPage()) {
            return true;
        }

        return false;
    }

    function handleLinkClick(event) {
        var target = event.target;
        while (target && target.tagName !== 'A') {
            target = target.parentNode;
        }

        if (!target || target.tagName !== 'A') return;

        var href = target.getAttribute('href');

        if (shouldInterceptLink(href, target)) {
            event.preventDefault();
            event.stopPropagation();
            redirectToLogin(true);
        }
    }

    function initEventDelegation() {
        document.addEventListener('click', handleLinkClick, true);
    }

    function performAccessControl() {
        if (isPublicPage() || isResultPage()) {
            return;
        }

        // 如果是Users角色可访问的路径，需要检查登录状态
        if (isUserAccessiblePath()) {
            if (!isLoggedIn) {
                redirectToLogin(true);
            }
            return;
        }

        // 其他路径暂时允许访问（可根据需要调整）
        // 如果需要所有非公开路径都需要登录，取消下面注释
        // if (!isLoggedIn) {
        //     redirectToLogin(true);
        // }
    }

    function initAuthGuard() {
        loadAuthStatus();

        checkServerAuthStatus(function(loggedIn) {
            hasCheckedStatus = true;
            performAccessControl();
        });

        initEventDelegation();

        window.addEventListener('pageshow', function() {
            loadAuthStatus();
            checkServerAuthStatus(function(loggedIn) {
                performAccessControl();
            });
        });

        window.addEventListener('hashchange', function() {
            performAccessControl();
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initAuthGuard);
    } else {
        initAuthGuard();
    }

    window.AuthGuard = {
        isLoggedIn: function() { return isLoggedIn; },
        setLoggedIn: function(status) { saveAuthStatus(status); },
        loadStatus: function() { return loadAuthStatus(); },
        checkStatus: function(callback) { checkServerAuthStatus(callback); },
        redirectToLogin: function(withOriginalUrl) { redirectToLogin(withOriginalUrl); },
        getTimestamp: function() { return authTimestamp; }
    };
})(window);