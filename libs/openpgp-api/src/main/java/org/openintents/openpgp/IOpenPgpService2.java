package org.openintents.openpgp;

import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Parcelable;
import android.os.RemoteException;

public interface IOpenPgpService2 extends IInterface {

    ParcelFileDescriptor createOutputPipe(int pipeId) throws RemoteException;

    Intent execute(Intent data, ParcelFileDescriptor input, int pipeId) throws RemoteException;

    abstract class Stub extends Binder implements IOpenPgpService2 {
        private static final String DESCRIPTOR = "org.openintents.openpgp.IOpenPgpService2";
        static final int TRANSACTION_createOutputPipe = FIRST_CALL_TRANSACTION + 0;
        static final int TRANSACTION_execute = FIRST_CALL_TRANSACTION + 1;

        public Stub() {
            this.attachInterface(this, DESCRIPTOR);
        }

        public static IOpenPgpService2 asInterface(IBinder obj) {
            if (obj == null) return null;
            IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
            if (iin instanceof IOpenPgpService2) {
                return (IOpenPgpService2) iin;
            }
            return new Proxy(obj);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            String descriptor = DESCRIPTOR;
            switch (code) {
                case INTERFACE_TRANSACTION:
                    reply.writeString(descriptor);
                    return true;
                case TRANSACTION_createOutputPipe: {
                    data.enforceInterface(descriptor);
                    int pipeId = data.readInt();
                    ParcelFileDescriptor result = this.createOutputPipe(pipeId);
                    reply.writeNoException();
                    if (result != null) {
                        reply.writeInt(1);
                        result.writeToParcel(reply, Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
                    } else {
                        reply.writeInt(0);
                    }
                    return true;
                }
                case TRANSACTION_execute: {
                    data.enforceInterface(descriptor);
                    Intent intentArg = data.readInt() != 0 ? Intent.CREATOR.createFromParcel(data) : null;
                    ParcelFileDescriptor inputArg = data.readInt() != 0
                        ? ParcelFileDescriptor.CREATOR.createFromParcel(data) : null;
                    int pipeId = data.readInt();
                    Intent result = this.execute(intentArg, inputArg, pipeId);
                    reply.writeNoException();
                    if (result != null) {
                        reply.writeInt(1);
                        result.writeToParcel(reply, Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
                    } else {
                        reply.writeInt(0);
                    }
                    return true;
                }
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }

        private static class Proxy implements IOpenPgpService2 {
            private final IBinder mRemote;

            Proxy(IBinder remote) {
                mRemote = remote;
            }

            @Override
            public IBinder asBinder() {
                return mRemote;
            }

            @Override
            public ParcelFileDescriptor createOutputPipe(int pipeId) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                ParcelFileDescriptor result;
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeInt(pipeId);
                    mRemote.transact(TRANSACTION_createOutputPipe, data, reply, 0);
                    reply.readException();
                    if (reply.readInt() != 0) {
                        result = ParcelFileDescriptor.CREATOR.createFromParcel(reply);
                    } else {
                        result = null;
                    }
                } finally {
                    reply.recycle();
                    data.recycle();
                }
                return result;
            }

            @Override
            public Intent execute(Intent dataArg, ParcelFileDescriptor input, int pipeId) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                Intent result;
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    if (dataArg != null) {
                        data.writeInt(1);
                        dataArg.writeToParcel(data, 0);
                    } else {
                        data.writeInt(0);
                    }
                    if (input != null) {
                        data.writeInt(1);
                        input.writeToParcel(data, 0);
                    } else {
                        data.writeInt(0);
                    }
                    data.writeInt(pipeId);
                    mRemote.transact(TRANSACTION_execute, data, reply, 0);
                    reply.readException();
                    if (reply.readInt() != 0) {
                        result = Intent.CREATOR.createFromParcel(reply);
                    } else {
                        result = null;
                    }
                } finally {
                    reply.recycle();
                    data.recycle();
                }
                return result;
            }
        }
    }
}
