package com.tejas.hidkeyboard;

import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

/**
 * Custom spinner adapter that displays Bluetooth device names with device-type icons.
 */
public class DeviceSpinnerAdapter extends ArrayAdapter<BluetoothDevice> {

    private final Context context;
    private final List<BluetoothDevice> devices;

    public DeviceSpinnerAdapter(Context context, List<BluetoothDevice> devices) {
        super(context, R.layout.device_spinner_item, devices);
        this.context = context;
        this.devices = devices;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        return createView(position, convertView, parent);
    }

    @Override
    public View getDropDownView(int position, View convertView, ViewGroup parent) {
        return createView(position, convertView, parent);
    }

    private View createView(int position, View convertView, ViewGroup parent) {
        if (convertView == null) {
            convertView = LayoutInflater.from(context).inflate(R.layout.device_spinner_item, parent, false);
        }

        ImageView icon = convertView.findViewById(R.id.device_icon);
        TextView nameText = convertView.findViewById(R.id.device_name);
        TextView typeText = convertView.findViewById(R.id.device_type);

        if (position < devices.size()) {
            BluetoothDevice device = devices.get(position);
            String name;
            try {
                name = device.getName();
                if (name == null || name.isEmpty()) name = device.getAddress();
            } catch (SecurityException e) {
                name = device.getAddress();
            }

            nameText.setText(name);

            // Determine device type from BluetoothClass
            int iconRes = R.drawable.ic_device_unknown;
            String typeName = "Unknown Device";

            try {
                BluetoothClass btClass = device.getBluetoothClass();
                if (btClass != null) {
                    int major = btClass.getMajorDeviceClass();
                    int deviceClass = btClass.getDeviceClass();

                    switch (major) {
                        case BluetoothClass.Device.Major.COMPUTER:
                            iconRes = R.drawable.ic_laptop;
                            typeName = "Computer";
                            break;
                        case BluetoothClass.Device.Major.PHONE:
                            iconRes = R.drawable.ic_phone;
                            typeName = "Phone";
                            break;
                        case BluetoothClass.Device.Major.AUDIO_VIDEO:
                            iconRes = R.drawable.ic_headset;
                            typeName = "Audio Device";
                            break;
                        case BluetoothClass.Device.Major.WEARABLE:
                            iconRes = R.drawable.ic_watch;
                            typeName = "Wearable";
                            break;
                        case BluetoothClass.Device.Major.PERIPHERAL:
                            iconRes = R.drawable.ic_bluetooth;
                            typeName = "Peripheral";
                            break;
                        default:
                            iconRes = R.drawable.ic_device_unknown;
                            typeName = "Bluetooth Device";
                            break;
                    }
                }
            } catch (SecurityException e) {
                // Permission denied — use default
            }

            icon.setImageResource(iconRes);
            typeText.setText(typeName);
        } else {
            nameText.setText("No paired devices");
            typeText.setText("Pair a device in system settings");
            icon.setImageResource(R.drawable.ic_device_unknown);
        }

        return convertView;
    }
}
