# Level of every sound session of Windows that belongs to a program started from the given folder tree.
# Used by cinema.ps1: a page behind a projector must not play through the speakers on its own.
Add-Type -TypeDefinition @'
using System; using System.Collections.Generic; using System.Runtime.InteropServices;
[ComImport,Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class DeviceEnumerator {}
[ComImport,Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface IMMDeviceEnumerator { int NotImpl1(); int GetDefaultAudioEndpoint(int flow,int role,out IMMDevice device); }
[ComImport,Guid("D666063F-1587-4E43-81F1-B948E807363F"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface IMMDevice { int Activate(ref Guid id,int context,IntPtr p,[MarshalAs(UnmanagedType.IUnknown)] out object o); }
[ComImport,Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface IAudioSessionManager2 { int A(); int B(); int GetSessionEnumerator(out IAudioSessionEnumerator e); }
[ComImport,Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface IAudioSessionEnumerator { int GetCount(out int n); int GetSession(int i,[MarshalAs(UnmanagedType.IUnknown)] out object s); }
[ComImport,Guid("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface IAudioSessionControl2 { int A(); int B(); int C(); int D(); int E(); int F(); int G(); int H(); int I(); int J(); int K(); int GetProcessId(out uint id); }
[ComImport,Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] interface IAudioMeterInformation { int GetPeakValue(out float peak); }
public static class SoundMeter {
  public static Dictionary<uint,float> Read() {
    var result=new Dictionary<uint,float>(); IMMDevice device; object o; IAudioSessionEnumerator all; int n;
    var id=new Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F");
    if (((IMMDeviceEnumerator)new DeviceEnumerator()).GetDefaultAudioEndpoint(0,1,out device)!=0) return result;
    device.Activate(ref id,23,IntPtr.Zero,out o); ((IAudioSessionManager2)o).GetSessionEnumerator(out all); all.GetCount(out n);
    for (int i=0;i<n;i++) { object s; all.GetSession(i,out s); uint pid; float peak; ((IAudioSessionControl2)s).GetProcessId(out pid); ((IAudioMeterInformation)s).GetPeakValue(out peak);
      float old; if (!result.TryGetValue(pid,out old) || peak>old) result[pid]=peak; }
    return result;
  }
}
'@
