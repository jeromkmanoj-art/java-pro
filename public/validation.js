const Validation = (() => {
    const MIN_USERNAME_LENGTH = 3;
    const MIN_PASSWORD_LENGTH = 6;
    const usernamePattern = /^[a-zA-Z0-9_]+$/;

    function validateUsername(username) {
        if (username.length < MIN_USERNAME_LENGTH) {
            return `Username must be at least ${MIN_USERNAME_LENGTH} characters.`;
        }
        if (!usernamePattern.test(username)) {
            return 'Invalid username. Use letters, numbers, or underscores only.';
        }
        return '';
    }

    function validatePassword(password) {
        if (password.length < MIN_PASSWORD_LENGTH) {
            return `Password must be at least ${MIN_PASSWORD_LENGTH} characters.`;
        }
        return '';
    }

    function showMessage(messageElement, message) {
        messageElement.className = 'msg-display msg-error';
        messageElement.textContent = message;
    }

    function validateLogin(username, password, messageElement) {
        const usernameError = validateUsername(username);
        const passwordError = validatePassword(password);
        if (usernameError || passwordError) {
            showMessage(messageElement, usernameError || passwordError);
            return false;
        }
        return true;
    }

    function validateRegistration(fullName, username, password, messageElement) {
        if (fullName.length < 2) {
            showMessage(messageElement, 'Please enter your full name.');
            return false;
        }
        const usernameError = validateUsername(username);
        const passwordError = validatePassword(password);
        if (usernameError || passwordError) {
            showMessage(messageElement, usernameError || passwordError);
            return false;
        }
        return true;
    }
return { validateLogin, validateRegistration };
})();

window.Validation = Validation;