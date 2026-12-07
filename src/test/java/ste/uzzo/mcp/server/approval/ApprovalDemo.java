package ste.uzzo.mcp.server.approval;

import java.util.List;

/** Shows the approval dialog by hand and prints the answer: not a test, run it from the command line. */
public final class ApprovalDemo {

    private ApprovalDemo() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println(ApprovalDialog.show(new GrantRequest("UzzoCoder", "7a84b3ea-eddb-11f1-ae82-976b6c1f3868",
            List.of("fs:rw:/home/ste/projects/viber", "https:r:/"))));
        System.exit(0);
    }
}
