(function(window) {
    'use strict';

    function showResultModal(type, title, message, buttons) {
        var modal = document.getElementById('resultModal');
        var icon = document.getElementById('resultModalIcon');
        var titleEl = document.getElementById('resultModalTitle');
        var messageEl = document.getElementById('resultModalMessage');
        var buttonsEl = document.getElementById('resultModalButtons');

        if (!modal) return;

        icon.className = 'result-modal-icon ' + type;
        icon.textContent = type === 'success' ? '✓' : '✕';
        titleEl.textContent = title;
        messageEl.textContent = message;

        buttonsEl.innerHTML = '';
        if (buttons && buttons.length > 0) {
            buttons.forEach(function(btn) {
                var button = document.createElement('button');
                button.className = 'result-modal-btn ' + (btn.primary ? 'result-modal-btn-primary' : 'result-modal-btn-secondary');
                button.textContent = btn.text;
                button.onclick = function() {
                    hideResultModal();
                    if (btn.onClick) {
                        btn.onClick();
                    }
                };
                buttonsEl.appendChild(button);
            });
        }

        modal.classList.add('show');
    }

    function hideResultModal() {
        var modal = document.getElementById('resultModal');
        if (modal) {
            modal.classList.remove('show');
        }
    }

    function saveAuthStatus() {
        try {
            sessionStorage.setItem('vrpano_logged_in', 'true');
            var authData = JSON.stringify({
                isLoggedIn: true,
                timestamp: Date.now()
            });
            sessionStorage.setItem('userAuthStatus', authData);
        } catch (e) {
            console.warn('sessionStorage unavailable');
        }
    }

    function handleLoginSubmit(event) {
        event.preventDefault();

        var form = document.getElementById('loginForm');
        if (!form) return false;

        var usernameInput = form.querySelector('input[name="username"]');
        var passwordInput = form.querySelector('input[name="password"]');

        var username = usernameInput ? usernameInput.value.trim() : '';
        var password = passwordInput ? passwordInput.value : '';

        var errors = [];

        if (!username) {
            errors.push('请输入用户名');
        } else if (username.length < 3) {
            errors.push('用户名长度不能少于3个字符');
        } else if (username.length > 50) {
            errors.push('用户名长度不能超过50个字符');
        }

        if (!password) {
            errors.push('请输入密码');
        } else if (password.length < 6) {
            errors.push('密码长度不能少于6个字符');
        } else if (password.length > 100) {
            errors.push('密码长度不能超过100个字符');
        }

        if (errors.length > 0) {
            showResultModal('error', '登录失败', errors.join('\n'), [
                { text: '确定', primary: true }
            ]);
            return false;
        }

        var formData = new FormData();
        formData.append('username', username);
        formData.append('password', password);

        fetch('/api/auth/login', {
            method: 'POST',
            credentials: 'include',
            body: formData
        })
        .then(function(response) {
            return response.json();
        })
        .then(function(data) {
            if (data.code === 200) {
                saveAuthStatus();
                showResultModal('success', '登录成功', '欢迎回来，' + (data.data && data.data.username ? data.data.username : username) + '！', [
                    { 
                        text: '确定', 
                        primary: true,
                        onClick: function() {
                            var urlParams = new URLSearchParams(window.location.search);
                            var redirectUrl = urlParams.get('redirect');
                            if (redirectUrl) {
                                window.location.href = decodeURIComponent(redirectUrl);
                            } else {
                                window.location.href = '/Users';
                            }
                        }
                    }
                ]);
            } else {
                showResultModal('error', '登录失败', data.message || '用户名或密码错误', [
                    { text: '确定', primary: true }
                ]);
            }
        })
        .catch(function(error) {
            showResultModal('error', '登录失败', '网络错误，请稍后重试', [
                { text: '确定', primary: true }
            ]);
        });

        return false;
    }

    function checkUrlParams() {
        var urlParams = new URLSearchParams(window.location.search);
        
        var registerSuccess = document.getElementById('registerSuccessMsg');
        if (urlParams.get('registered') === 'true' && registerSuccess) {
            registerSuccess.style.display = 'block';
            setTimeout(function() {
                registerSuccess.style.display = 'none';
            }, 5000);
        }

        var logoutSuccess = document.getElementById('logoutSuccessMsg');
        if (urlParams.get('logout') === 'true' && logoutSuccess) {
            logoutSuccess.style.display = 'block';
            setTimeout(function() {
                logoutSuccess.style.display = 'none';
            }, 5000);
        }

        var sessionExpired = document.getElementById('sessionExpiredMsg');
        if (urlParams.get('expired') === 'true' && sessionExpired) {
            sessionExpired.style.display = 'block';
            setTimeout(function() {
                sessionExpired.style.display = 'none';
            }, 5000);
        }
    }

    function initLoginPage() {
        var form = document.getElementById('loginForm');
        if (form) {
            form.addEventListener('submit', handleLoginSubmit);
        }

        checkUrlParams();

        var modal = document.getElementById('resultModal');
        if (modal) {
            modal.addEventListener('click', function(e) {
                if (e.target === modal) {
                    hideResultModal();
                }
            });
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initLoginPage);
    } else {
        initLoginPage();
    }

    window.LoginPage = {
        showResultModal: showResultModal,
        hideResultModal: hideResultModal,
        handleLoginSubmit: handleLoginSubmit
    };

})(window);