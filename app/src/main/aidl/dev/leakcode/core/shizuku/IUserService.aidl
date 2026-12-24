package dev.leakcode.core.shizuku;

/**
 * Shizuku runs this interface in a shell-uid process. The explicit
 * transaction ids for destroy/exit are part of the Shizuku UserService
 * contract; without them the privileged host cannot tear the service down.
 */
interface IUserService {
    void destroy() = 16777114;
    void exit() = 16777113;
    String run(String cmd) = 1;
}
