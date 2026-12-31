package cn.iocoder.yudao.framework.web.core.handler;

final class HiddenMessageException extends Exception {

    HiddenMessageException(Throwable origin) {
        super(origin.getClass().getName(),
                origin.getCause() == null ? null : new HiddenMessageException(origin.getCause()));
        setStackTrace(origin.getStackTrace());
    }

    @Override
    public String toString() {
        return getMessage();
    }

}
