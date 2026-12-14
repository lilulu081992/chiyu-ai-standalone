#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
齿语 AI 密码工具

背景：sys_user.password_hash 存的是 PBKDF2-HMAC-SHA256 摘要，
格式为  pbkdf2$sha256$轮数$盐(base64)$摘要(base64)
摘要不可逆，无法"解密"。本工具解决实际需要的三件事：

  1. 校验 —— 判断某个明文密码是否与库里这条摘要匹配
  2. 生成 —— 为新密码生成符合后端格式的摘要，可直接 UPDATE 入库
  3. 出 SQL —— 打印可直接执行的 UPDATE 语句

算法参数与后端 com.chiyu.auth.PasswordEncoder 完全一致：
  PBKDF2WithHmacSHA256 / 120000 轮 / 256 bit / 16 字节随机盐
所以本工具生成的串后端能直接校验通过。

用法：
  python pwd.py check "Admin@123" "pbkdf2$sha256$120000$....$...."
  python pwd.py gen "MyNewPass123"
  python pwd.py sql admin "MyNewPass123"

注意：
  - 本工具不联网、不连库，只做计算与打印
  - 生成的 UPDATE 语句请自行确认后再执行
  - 生产环境改密码请优先用运营后台的「重置密码」入口，那里会同时
    解除登录锁定、置强制改密标记，并留下操作记录
"""

import base64
import hashlib
import hmac
import os
import sys

ITERATIONS = 120000
KEY_LEN = 32
SALT_LEN = 16
PREFIX = "pbkdf2$sha256$"


def gen(password: str) -> str:
    salt = os.urandom(SALT_LEN)
    dk = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, ITERATIONS, dklen=KEY_LEN)
    return "%s%d$%s$%s" % (
        PREFIX,
        ITERATIONS,
        base64.b64encode(salt).decode(),
        base64.b64encode(dk).decode(),
    )


def check(password: str, stored: str) -> bool:
    if not stored or not stored.startswith(PREFIX):
        return False
    parts = stored[len(PREFIX):].split("$")
    if len(parts) != 3:
        return False
    try:
        iterations = int(parts[0])
        salt = base64.b64decode(parts[1])
        expected = base64.b64decode(parts[2])
    except Exception:
        return False
    actual = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, iterations, dklen=len(expected))
    return hmac.compare_digest(expected, actual)


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 1
    cmd = sys.argv[1]

    if cmd == "gen" and len(sys.argv) == 3:
        print(gen(sys.argv[2]))
        return 0

    if cmd == "check" and len(sys.argv) == 4:
        ok = check(sys.argv[2], sys.argv[3])
        print("匹配" if ok else "不匹配")
        return 0 if ok else 2

    if cmd == "sql" and len(sys.argv) == 4:
        username, password = sys.argv[2], sys.argv[3]
        h = gen(password)
        print("-- 改密码，并置为「首次登录须改密」、清空失败次数与锁定")
        print("UPDATE sys_user")
        print("   SET password_hash   = '%s'," % h)
        print("       must_change_password = 1,")
        print("       fail_count      = 0,")
        print("       locked_until    = NULL")
        print(" WHERE username = '%s';" % username)
        print("-- 校验：python pwd.py check '%s' '%s'" % (password, h))
        return 0

    print(__doc__)
    return 1


if __name__ == "__main__":
    sys.exit(main())
