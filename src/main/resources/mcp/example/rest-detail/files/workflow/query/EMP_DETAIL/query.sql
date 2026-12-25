SELECT emp_id, emp_name, dept_name, use_yn
  FROM emp
 WHERE emp_id = #{emp_id}
