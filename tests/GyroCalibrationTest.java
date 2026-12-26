import com.th4rv4.zukinav.motion.GyroZeroSamples;
public class GyroCalibrationTest {
  public static void main(String[] args) {
    GyroZeroSamples stable=new GyroZeroSamples(), moved=new GyroZeroSamples(), tooShort=new GyroZeroSamples(), noisy=new GyroZeroSamples();
    for(int i=0;i<210;i++){
      long t=1_000_000L+i*20_000_000L;
      stable.add(t,0.004,-0.003,0.002);
      moved.add(t,i==80?0.20:0.004,-0.003,0.002);
      noisy.add(t,i%2==0?0.03:-0.03,0,0);
      if(i<30)tooShort.add(t,0,0,0);
    }
    double[] bias=stable.result();
    if(bias==null||Math.abs(bias[0]-0.004)>0.000001||Math.abs(bias[1]+0.003)>0.000001||Math.abs(bias[2]-0.002)>0.000001)
       throw new AssertionError("Stable bias incorrect");
    if(moved.result()!=null||tooShort.result()!=null||noisy.result()!=null)
       throw new AssertionError("Unstable or insufficient samples accepted");
    System.out.println("PASS: measured stationary bias; rejects moved, noisy, short samples");
  }
}
