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

    function validateEmail(email) {
        return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email);
    }

    function handleRegisterSubmit(event) {
        event.preventDefault();

        var form = document.getElementById('registerForm');
        if (!form) return false;

        var username = form.querySelector('input[name="username"]') ? form.querySelector('input[name="username"]').value.trim() : '';
        var password = form.querySelector('input[name="password"]') ? form.querySelector('input[name="password"]').value : '';
        var passwordConfirm = form.querySelector('input[name="passwordConfirm"]') ? form.querySelector('input[name="passwordConfirm"]').value : '';
        var email = form.querySelector('input[name="email"]') ? form.querySelector('input[name="email"]').value.trim() : '';
        var phone = form.querySelector('input[name="phone"]') ? form.querySelector('input[name="phone"]').value.trim() : '';

        var errors = [];

        if (!username) {
            errors.push('请输入用户名');
        } else if (username.length < 3) {
            errors.push('用户名长度不能少于3个字符');
        } else if (username.length > 50) {
            errors.push('用户名长度不能超过50个字符');
        } else if (!/^[a-zA-Z0-9_]+$/.test(username)) {
            errors.push('用户名只能包含字母、数字和下划线');
        }

        if (!password) {
            errors.push('请输入密码');
        } else if (password.length < 6) {
            errors.push('密码长度不能少于6个字符');
        } else if (password.length > 100) {
            errors.push('密码长度不能超过100个字符');
        }

        if (!passwordConfirm) {
            errors.push('请输入确认密码');
        } else if (password !== passwordConfirm) {
            errors.push('两次输入的密码不一致');
        }

        if (email && !validateEmail(email)) {
            errors.push('请输入有效的邮箱地址');
        }

        if (errors.length > 0) {
            showResultModal('error', '注册失败', errors.join('\n'), [
                { text: '确定', primary: true }
            ]);
            return false;
        }

        var formData = new FormData();
        formData.append('username', username);
        formData.append('password', password);
        formData.append('email', email);
        formData.append('phone', phone);

        fetch('/api/auth/register', {
            method: 'POST',
            credentials: 'include',
            body: formData
        })
        .then(function(response) {
            return response.json();
        })
        .then(function(data) {
            if (data.code === 200) {
                showResultModal('success', '注册成功', '账号创建成功！请使用您的账号登录。', [
                    { 
                        text: '确定', 
                        primary: true,
                        onClick: function() {
                            window.location.href = '/Login?registered=true';
                        }
                    }
                ]);
            } else {
                showResultModal('error', '注册失败', data.message || '注册失败，请稍后重试', [
                    { text: '确定', primary: true }
                ]);
            }
        })
        .catch(function(error) {
            showResultModal('error', '注册失败', '网络错误，请稍后重试', [
                { text: '确定', primary: true }
            ]);
        });

        return false;
    }

    function initRegisterPage() {
        var form = document.getElementById('registerForm');
        if (form) {
            form.addEventListener('submit', handleRegisterSubmit);
        }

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
        document.addEventListener('DOMContentLoaded', initRegisterPage);
    } else {
        initRegisterPage();
    }

    window.RegisterPage = {
        showResultModal: showResultModal,
        hideResultModal: hideResultModal,
        handleRegisterSubmit: handleRegisterSubmit
    };

})(window);