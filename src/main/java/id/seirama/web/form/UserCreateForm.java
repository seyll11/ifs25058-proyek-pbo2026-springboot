package id.seirama.web.form;

import id.seirama.model.UserRole;

public class UserCreateForm extends RegisterForm {
    private UserRole role = UserRole.USER;

    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }
}
